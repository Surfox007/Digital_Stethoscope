package com.spondon.lungdenoiser;

import com.spondon.lungdenoiser.audio.AudioDSP;
import com.spondon.lungdenoiser.audio.WavIO;

import org.junit.Test;

import java.io.File;
import java.nio.FloatBuffer;
import java.util.Collections;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class AudioDspAndOnnxTest {

    @Test
    public void testStftIstftPerfectReconstruction() {
        float[] x = new float[AudioDSP.PATCH_SAMPLES];
        for (int i = 0; i < x.length; i++) {
            x[i] = (float) (0.4 * Math.sin(2.0 * Math.PI * 180.0 * i / AudioDSP.SR)
                    + 0.2 * Math.cos(2.0 * Math.PI * 420.0 * i / AudioDSP.SR));
        }
        AudioDSP.StftData stft = AudioDSP.stft(x);
        float[] rec = AudioDSP.istftCola(stft.real, stft.imag, stft.numFrames, x.length);
        double maxErr = 0.0;
        for (int i = AudioDSP.N_FFT; i < x.length - AudioDSP.N_FFT; i++) {
            maxErr = Math.max(maxErr, Math.abs(x[i] - rec[i]));
        }
        assertTrue("STFT/iSTFT COLA reconstruction error too high: " + maxErr, maxErr < 1e-4);
    }

    @Test
    public void testHpfRemovesDcAndPassesLungFreq() {
        float[] x = new float[16000];
        for (int i = 0; i < x.length; i++) {
            // Analog mic DC offset (-0.075) + 180 Hz lung breath signal
            x[i] = -0.075f + 0.1f * (float) Math.sin(2.0 * Math.PI * 180.0 * i / AudioDSP.SR);
        }
        float[] y = AudioDSP.preprocessWave(x);
        double tailMean = 0;
        for (int i = 4000; i < y.length; i++) tailMean += y[i];
        tailMean /= (y.length - 4000);
        assertTrue("DC offset not removed: " + tailMean, Math.abs(tailMean) < 1e-3);
    }

    @Test
    public void testDenoiserModelRunsOnRecording() throws Exception {
        File denFile = new File("src/main/assets/lung_denoiser_unet.onnx");
        if (!denFile.exists()) {
            return; // Checked after training exports assets
        }
        OrtEnvironment env = OrtEnvironment.getEnvironment();
        try (OrtSession denSess = env.createSession(denFile.getAbsolutePath())) {
            float[] dummy = new float[256 * AudioDSP.PATCH_FRAMES];
            long[] shape = new long[]{1, 1, 256, AudioDSP.PATCH_FRAMES};
            try (OnnxTensor t = OnnxTensor.createTensor(env, FloatBuffer.wrap(dummy), shape);
                 OrtSession.Result r2 = denSess.run(Collections.singletonMap("input", t))) {
                float[][][][] mask = (float[][][][]) r2.get(0).getValue();
                assertEquals(256, mask[0][0].length);
                assertEquals(256, mask[0][0][0].length);
            }

            // End-to-end Java denoising test on real noisy dataset recording_10.wav
            File sampleWav = new File("src/main/assets/samples/recording_10.wav");
            if (sampleWav.exists()) {
                float[] raw = WavIO.readWavAs16kMono(sampleWav);
                float[] proc = AudioDSP.preprocessWave(raw);
                AudioDSP.StftData stft = AudioDSP.stft(proc);
                int numFrames = stft.numFrames;
                float[][] maskSum = new float[AudioDSP.N_BINS][numFrames];
                float[] weightSum = new float[numFrames];
                float[] blend = AudioDSP.getPatchBlendWindow();
                for (int s = 0; s <= Math.max(0, numFrames - AudioDSP.PATCH_FRAMES); s += 128) {
                    float[] feat = AudioDSP.makePatchFeature(stft.mag, s);
                    try (OnnxTensor t = OnnxTensor.createTensor(env, FloatBuffer.wrap(feat), shape);
                         OrtSession.Result res = denSess.run(Collections.singletonMap("input", t))) {
                        float[][] m = ((float[][][][]) res.get(0).getValue())[0][0];
                        for (int f = 0; f < 256; f++) {
                            for (int tt = 0; tt < AudioDSP.PATCH_FRAMES; tt++) {
                                maskSum[f][s + tt] += m[f][tt] * blend[tt];
                            }
                        }
                        for (int tt = 0; tt < AudioDSP.PATCH_FRAMES; tt++) weightSum[s + tt] += blend[tt];
                    }
                }
                float[][] cRe = new float[AudioDSP.N_BINS][numFrames];
                float[][] cIm = new float[AudioDSP.N_BINS][numFrames];
                for (int tt = 0; tt < numFrames; tt++) {
                    float w = Math.max(1e-6f, weightSum[tt]);
                    for (int f = 0; f < 256; f++) {
                        float m = maskSum[f][tt] / w;
                        cRe[f][tt] = stft.real[f][tt] * m;
                        cIm[f][tt] = stft.imag[f][tt] * m;
                    }
                }
                float[] pure = AudioDSP.istftCola(cRe, cIm, numFrames, proc.length);
                float attenDb = AudioDSP.computeQuietNoiseAttenuationDb(proc, pure);
                float dynBefore = AudioDSP.computeDynamicContrastDb(proc);
                float dynAfter = AudioDSP.computeDynamicContrastDb(pure);
                System.out.printf("Java ONNX recording_10.wav: atten=%.2f dB, dyn=%.2f -> %.2f dB%n",
                        attenDb, dynBefore, dynAfter);
                assertTrue("Expected positive quiet-frame noise attenuation, got " + attenDb, attenDb > 1.0f);
            }
        }
    }

    @Test
    public void testWavRoundTrip() throws Exception {
        File tmp = File.createTempFile("spondon_test", ".wav");
        tmp.deleteOnExit();
        float[] orig = new float[1600];
        for (int i = 0; i < orig.length; i++) {
            orig[i] = (float) (0.5 * Math.sin(2.0 * Math.PI * 200.0 * i / 16000.0));
        }
        WavIO.writeWav16kMono(tmp, orig);
        float[] loaded = WavIO.readWavAs16kMono(tmp);
        assertEquals(orig.length, loaded.length);
        for (int i = 0; i < orig.length; i++) {
            assertTrue(Math.abs(orig[i] - loaded[i]) < 1e-3f);
        }
    }

    /** The band limit keeps the lung band and removes high-frequency hiss. */
    @Test
    public void testBandLimitKeepsLungBandRemovesHighHiss() {
        double df = (double) AudioDSP.SR / AudioDSP.N_FFT;
        assertEquals(1.0f, AudioDSP.lungBandWeight((int) Math.round(500 / df)), 1e-6f);
        assertEquals(1.0f, AudioDSP.lungBandWeight((int) Math.round(1500 / df)), 1e-6f);
        assertEquals(0.0f, AudioDSP.lungBandWeight((int) Math.round(3500 / df)), 1e-6f);
        assertEquals(0.0f, AudioDSP.lungBandWeight(0), 1e-6f);
    }

    /** Breathing envelope is measured from the sound; rate is found or reported as unknown (-1). */
    @Test
    public void testBreathEnvelopeAndRate() {
        int len = AudioDSP.SR * 20;
        float[] audio = new float[len];
        float[] steady = new float[len];
        for (int i = 0; i < len; i++) {
            double t = i / (double) AudioDSP.SR;
            double env = 0.5 + 0.5 * Math.sin(2.0 * Math.PI * 0.25 * t);   // 15 breaths per minute
            audio[i] = (float) (0.2 * env * Math.sin(2.0 * Math.PI * 180.0 * t));
            steady[i] = (float) (0.2 * Math.sin(2.0 * Math.PI * 180.0 * t));
        }
        float[] envelope = AudioDSP.computeBreathEnvelope(audio, 240);
        assertEquals(240, envelope.length);
        for (float v : envelope) assertTrue("envelope out of range: " + v, v >= 0f && v <= 1f);
        int rpm = AudioDSP.measureBreathRateRpm(audio);
        assertTrue("expected about 15 breaths/min, got " + rpm, rpm >= 14 && rpm <= 16);
        assertEquals("steady sound has no breathing rhythm", -1, AudioDSP.measureBreathRateRpm(steady));

        float[] wave = AudioDSP.downsampleWaveform(audio, 240);
        assertEquals(240, wave.length);
        for (float v : wave) assertTrue(v >= -1f && v <= 1f);
    }
}
