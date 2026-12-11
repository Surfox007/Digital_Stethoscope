package com.spondon.lungdenoiser.audio;

import android.content.Context;
import android.content.res.AssetManager;

import com.spondon.lungdenoiser.model.DenoiseResult;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;

/**
 * On-device noise removal with lung_denoiser_unet.onnx (a U-Net trained on SPRSound
 * recordings mixed with synthetic electrical noise; see ml/ in the project).
 *
 * Pipeline:
 *   1. DC removal + 45 Hz high-pass (handling rumble)
 *   2. STFT, U-Net mask for overlapping 256x256 patches, blended with a Hann window
 *   3. Lung band limit: 70 Hz to 1.8 kHz, fading to zero at 2.5 kHz
 *   4. Inverse STFT, 40 ms fade in and out
 * Test set (ml/evaluate.py): lung-band SI-SDR rises by about 10 to 11 dB at 0 to 10 dB input SNR.
 */
public class LungDenoiserEngine {

    public interface ProgressCallback {
        void onProgress(int percent, String stage);
    }

    private static LungDenoiserEngine instance;
    private final OrtEnvironment env;
    private final OrtSession denoiserSession;

    private LungDenoiserEngine(Context context) throws IOException, OrtException {
        // Load the exported U-Net ONNX model from app assets once and reuse it
        env = OrtEnvironment.getEnvironment();
        AssetManager am = context.getApplicationContext().getAssets();
        byte[] denBytes = readAsset(am, "lung_denoiser_unet.onnx");
        OrtSession.SessionOptions opts = new OrtSession.SessionOptions();
        opts.setIntraOpNumThreads(Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors())));
        denoiserSession = env.createSession(denBytes, opts);
    }

    public static synchronized LungDenoiserEngine getInstance(Context context) throws IOException, OrtException {
        if (instance == null) {
            instance = new LungDenoiserEngine(context);
        }
        return instance;
    }

    private static byte[] readAsset(AssetManager am, String name) throws IOException {
        try (InputStream is = am.open(name);
             ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[16384];
            int n;
            while ((n = is.read(buf)) != -1) {
                baos.write(buf, 0, n);
            }
            return baos.toByteArray();
        }
    }

    public DenoiseResult denoise(float[] rawInput, ProgressCallback cb) throws OrtException {
        long tStart = System.currentTimeMillis();
        // Step 1: Remove DC offset and 45 Hz handling rumble
        if (cb != null) cb.onProgress(5, "Removing DC offset & low rumble…");
        float[] proc = AudioDSP.preprocessWave(rawInput);
        int origLen = proc.length;

        // Pad the end so the whole recording fits neatly into 256-frame U-Net patches
        int padLen = Math.max(0, AudioDSP.PATCH_SAMPLES - origLen);
        if (origLen > AudioDSP.PATCH_SAMPLES) {
            int stepSamples = 128 * AudioDSP.HOP;
            int rem = (origLen - AudioDSP.PATCH_SAMPLES) % stepSamples;
            if (rem != 0) padLen = stepSamples - rem;
        }
        float[] xPad = proc;
        if (padLen > 0) {
            xPad = new float[origLen + padLen];
            System.arraycopy(proc, 0, xPad, 0, origLen);
        }

        // Step 2: Convert waveform to STFT spectrogram and predict U-Net noise mask
        AudioDSP.StftData stft = AudioDSP.stft(xPad);
        int numFrames = stft.numFrames;
        float[][] mask = unetMask(stft, cb);

        // Step 3: Multiply spectrogram by U-Net mask and 70 Hz–2.5 kHz lung-band limit
        if (cb != null) cb.onProgress(90, "Rebuilding the cleaned sound…");
        float[][] cleanReal = new float[AudioDSP.N_BINS][numFrames];
        float[][] cleanImag = new float[AudioDSP.N_BINS][numFrames];
        for (int f = 0; f < AudioDSP.N_BINS - 1; f++) {      // bin 256 (8 kHz) stays zero
            float band = AudioDSP.lungBandWeight(f);
            if (band == 0f) continue;
            for (int t = 0; t < numFrames; t++) {
                float m = mask[f][t] * band;
                cleanReal[f][t] = stft.real[f][t] * m;
                cleanImag[f][t] = stft.imag[f][t] * m;
            }
        }
        // Step 4: Rebuild waveform via Inverse STFT and trim padding back to original length
        float[] outPadded = AudioDSP.istftCola(cleanReal, cleanImag, numFrames, xPad.length);
        float[] pure = new float[origLen];
        System.arraycopy(outPadded, 0, pure, 0, origLen);

        // Click-free 40 ms fade in / fade out
        int fade = Math.min(640, origLen / 8);
        for (int i = 0; i < fade; i++) {
            float g = (float) (0.5 * (1.0 - Math.cos(Math.PI * i / fade)));
            pure[i] *= g;
            pure[origLen - 1 - i] *= g;
        }
        for (int i = 0; i < origLen; i++) {
            pure[i] = Math.max(-1f, Math.min(1f, pure[i]));
        }

        DenoiseResult dr = new DenoiseResult();
        dr.rawProcessed = proc;
        dr.pureLung = pure;
        dr.dynamicContrastBeforeDb = AudioDSP.computeDynamicContrastDb(proc);
        dr.dynamicContrastAfterDb = AudioDSP.computeDynamicContrastDb(pure);
        dr.noiseAttenuationDb = AudioDSP.computeQuietNoiseAttenuationDb(proc, pure);
        dr.inferenceTimeMs = System.currentTimeMillis() - tStart;

        if (cb != null) cb.onProgress(100, "Clean lung sound ready");
        return dr;
    }

    /** U-Net mask [257][frames] from overlapping 256x256 patches, blended with a Hann window. */
    private float[][] unetMask(AudioDSP.StftData stft, ProgressCallback cb) throws OrtException {
        int numFrames = stft.numFrames;
        float[][] maskSum = new float[AudioDSP.N_BINS][numFrames];
        float[] weightSum = new float[numFrames];
        float[] blendWin = AudioDSP.getPatchBlendWindow();
        List<Integer> starts = buildWindowStarts(numFrames);
        long[] shape = new long[]{1, 1, 256, AudioDSP.PATCH_FRAMES};

        for (int idx = 0; idx < starts.size(); idx++) {
            int s = starts.get(idx);
            if (cb != null) {
                int pct = 10 + (int) (78f * (idx + 1) / starts.size());
                cb.onProgress(pct, "AI noise removal (" + (idx + 1) + "/" + starts.size() + ")…");
            }
            float[] feat = AudioDSP.makePatchFeature(stft.mag, s);
            try (OnnxTensor tensor = OnnxTensor.createTensor(env, FloatBuffer.wrap(feat), shape);
                 OrtSession.Result res = denoiserSession.run(Collections.singletonMap("input", tensor))) {
                float[][] m = ((float[][][][]) res.get(0).getValue())[0][0]; // [256][256]
                for (int f = 0; f < 256; f++) {
                    float[] mRow = m[f];
                    float[] sumRow = maskSum[f];
                    for (int t = 0; t < AudioDSP.PATCH_FRAMES; t++) {
                        sumRow[s + t] += mRow[t] * blendWin[t];
                    }
                }
                for (int t = 0; t < AudioDSP.PATCH_FRAMES; t++) {
                    weightSum[s + t] += blendWin[t];
                }
            }
        }
        for (int t = 0; t < numFrames; t++) {
            float w = Math.max(1e-6f, weightSum[t]);
            for (int f = 0; f < 256; f++) maskSum[f][t] /= w;
        }
        return maskSum;
    }

    private static List<Integer> buildWindowStarts(int numFrames) {
        List<Integer> starts = new ArrayList<>();
        int maxStart = Math.max(0, numFrames - AudioDSP.PATCH_FRAMES);
        for (int s = 0; s <= maxStart; s += 128) {
            starts.add(s);
        }
        if (starts.isEmpty()) {
            starts.add(0);
        } else if (starts.get(starts.size() - 1) < maxStart) {
            starts.add(maxStart);
        }
        return starts;
    }
}
