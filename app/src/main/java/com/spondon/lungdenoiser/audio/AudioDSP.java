package com.spondon.lungdenoiser.audio;

/**
 * Exact digital signal processing engine matching ml_training/train_and_export.py:
 *   - 16,000 Hz mono
 *   - DC offset removal + 2nd-order Butterworth 45 Hz HPF (exact SciPy SOS coefficients)
 *   - 512-pt Radix-2 Cooley-Tukey FFT/iFFT, HOP = 128, periodic sqrt(Hann) COLA window
 *   - Gain-invariant log-magnitude patch normalization [0, 1]
 */
public final class AudioDSP {

    public static final int SR = 16000;
    public static final int N_FFT = 512;
    public static final int N_BINS = 257; // N_FFT / 2 + 1
    public static final int HOP = 128;
    public static final int PATCH_FRAMES = 256;
    public static final int PATCH_SAMPLES = (PATCH_FRAMES - 1) * HOP + N_FFT; // 33152

    // Exact 2nd-order Butterworth 45 Hz HPF @ 16kHz from scipy.signal.butter(2, 45.0, 'hp', fs=16000, output='sos')
    private static final double HPF_B0 = 0.9875821347049547;
    private static final double HPF_B1 = -1.9751642694099094;
    private static final double HPF_B2 = 0.9875821347049547;
    private static final double HPF_A1 = -1.9750100600862954;
    private static final double HPF_A2 = 0.9753184787335250;

    private static final float[] SQRT_HANN = new float[N_FFT];
    private static final float[] HANN_PATCH_BLEND = new float[PATCH_FRAMES];
    private static final int[] BIT_REV = new int[N_FFT];
    private static final float[] COS_TABLE = new float[N_FFT / 2];
    private static final float[] SIN_TABLE = new float[N_FFT / 2];

    static {
        for (int n = 0; n < N_FFT; n++) {
            SQRT_HANN[n] = (float) Math.sqrt(0.5 * (1.0 - Math.cos(2.0 * Math.PI * n / N_FFT)));
        }
        for (int t = 0; t < PATCH_FRAMES; t++) {
            double h = 0.5 * (1.0 - Math.cos(2.0 * Math.PI * t / (PATCH_FRAMES - 1)));
            HANN_PATCH_BLEND[t] = (float) (h + 0.05);
        }
        int bits = 9; // log2(512)
        for (int i = 0; i < N_FFT; i++) {
            int r = 0;
            for (int b = 0; b < bits; b++) {
                r = (r << 1) | ((i >> b) & 1);
            }
            BIT_REV[i] = r;
        }
        for (int i = 0; i < N_FFT / 2; i++) {
            double angle = -2.0 * Math.PI * i / N_FFT;
            COS_TABLE[i] = (float) Math.cos(angle);
            SIN_TABLE[i] = (float) Math.sin(angle);
        }
    }

    private AudioDSP() {}

    // Lung band: 0 below 40 Hz, 1 from 70 Hz to 1.8 kHz, 0 above 2.5 kHz (cosine fades)
    private static final float[] LUNG_BAND = buildLungBand();

    /** Weight of FFT bin {@code bin} in the lung band (0 to 1). */
    public static float lungBandWeight(int bin) {
        return LUNG_BAND[bin];
    }

    private static float[] buildLungBand() {
        float[] w = new float[N_BINS];
        double df = (double) SR / N_FFT;
        for (int f = 0; f < N_BINS; f++) {
            double hz = f * df;
            double v;
            if (hz < 40) v = 0;
            else if (hz < 70) v = 0.5 - 0.5 * Math.cos(Math.PI * (hz - 40) / 30);
            else if (hz <= 1800) v = 1;
            else if (hz < 2500) v = 0.5 + 0.5 * Math.cos(Math.PI * (hz - 1800) / 700);
            else v = 0;
            w[f] = (float) v;
        }
        return w;
    }

    public static float[] getPatchBlendWindow() {
        return HANN_PATCH_BLEND;
    }

    /**
     * Removes analog microphone DC offset and filters sub-45Hz body/handling rumble.
     */
    public static float[] preprocessWave(float[] input) {
        if (input == null || input.length == 0) return new float[0];
        double sum = 0.0;
        for (float v : input) sum += v;
        float mean = (float) (sum / input.length);

        float[] out = new float[input.length];
        double z1 = 0.0, z2 = 0.0; // Direct Form II Transposed
        for (int i = 0; i < input.length; i++) {
            double x = input[i] - mean;
            double y = HPF_B0 * x + z1;
            z1 = HPF_B1 * x - HPF_A1 * y + z2;
            z2 = HPF_B2 * x - HPF_A2 * y;
            out[i] = (float) y;
        }
        return out;
    }

    public static class StftData {
        public final int numFrames;
        public final float[][] real; // [N_BINS][numFrames]
        public final float[][] imag; // [N_BINS][numFrames]
        public final float[][] mag;  // [N_BINS][numFrames]

        public StftData(int numFrames) {
            this.numFrames = numFrames;
            this.real = new float[N_BINS][numFrames];
            this.imag = new float[N_BINS][numFrames];
            this.mag = new float[N_BINS][numFrames];
        }
    }

    // Computes 512-point STFT spectrogram (real, imag, magnitude) with 128-sample hop
    public static StftData stft(float[] x) {
        int numFrames = Math.max(0, (x.length - N_FFT) / HOP + 1);
        StftData stft = new StftData(numFrames);
        float[] re = new float[N_FFT];
        float[] im = new float[N_FFT];

        for (int t = 0; t < numFrames; t++) {
            int offset = t * HOP;
            for (int n = 0; n < N_FFT; n++) {
                re[n] = x[offset + n] * SQRT_HANN[n]; // apply sqrt-Hann window to avoid spectral leakage
                im[n] = 0f;
            }
            fft512(re, im, false);
            for (int f = 0; f < N_BINS; f++) {
                float r = re[f];
                float m = im[f];
                stft.real[f][t] = r;
                stft.imag[f][t] = m;
                stft.mag[f][t] = (float) Math.hypot(r, m);
            }
        }
        return stft;
    }

    // Rebuilds time-domain audio from STFT using Inverse FFT and Constant Overlap-Add
    public static float[] istftCola(float[][] real, float[][] imag, int numFrames, int outLen) {
        float[] out = new float[outLen];
        float[] winAcc = new float[outLen];
        float[] re = new float[N_FFT];
        float[] im = new float[N_FFT];

        for (int t = 0; t < numFrames; t++) {
            // Mirror positive frequencies to negative frequencies (Hermitian symmetry for real audio)
            re[0] = real[0][t];
            im[0] = 0f;
            re[N_FFT / 2] = real[N_FFT / 2][t];
            im[N_FFT / 2] = 0f;
            for (int f = 1; f < N_FFT / 2; f++) {
                float r = real[f][t];
                float m = imag[f][t];
                re[f] = r;
                im[f] = m;
                re[N_FFT - f] = r;
                im[N_FFT - f] = -m;
            }
            fft512(re, im, true); // inverse FFT

            // Overlap-add each windowed frame back into the output buffer
            int s = t * HOP;
            for (int n = 0; n < N_FFT && s + n < outLen; n++) {
                float w = SQRT_HANN[n];
                out[s + n] += re[n] * w;
                winAcc[s + n] += w * w;
            }
        }
        // Normalize by accumulated window energy so amplitude stays exact
        for (int i = 0; i < outLen; i++) {
            if (winAcc[i] > 1e-6f) {
                out[i] /= winAcc[i];
            }
        }
        return out;
    }

    /**
     * Exact gain-invariant [256 x 256] normalized input feature matching Python make_patch_feature().
     */
    public static float[] makePatchFeature(float[][] mag, int frameStart) {
        double sum = 0.0;
        for (int f = 0; f < 256; f++) {
            float[] row = mag[f];
            for (int t = 0; t < PATCH_FRAMES; t++) {
                sum += row[frameStart + t];
            }
        }
        float patchMean = (float) (sum / (256 * PATCH_FRAMES)) + 1e-7f;
        float[] feat = new float[256 * PATCH_FRAMES];
        for (int f = 0; f < 256; f++) {
            float[] row = mag[f];
            int base = f * PATCH_FRAMES;
            for (int t = 0; t < PATCH_FRAMES; t++) {
                double val = (Math.log10(row[frameStart + t] / patchMean + 1e-3) + 3.0) / 4.5;
                if (val < 0.0) val = 0.0;
                else if (val > 1.0) val = 1.0;
                feat[base + t] = (float) val;
            }
        }
        return feat;
    }

    /**
     * Computes 16-band spectrum energy (50 Hz to 4 kHz) in [0, 1] for live AcousticGraphView.
     */
    public static float[] compute16BandSpectrum(float[] recentSamples) {
        float[] bands = new float[16];
        if (recentSamples == null || recentSamples.length < N_FFT) return bands;

        int start = recentSamples.length - N_FFT;
        float[] re = new float[N_FFT];
        float[] im = new float[N_FFT];
        float mean = 0f;
        for (int i = 0; i < N_FFT; i++) mean += recentSamples[start + i];
        mean /= N_FFT;
        for (int i = 0; i < N_FFT; i++) {
            re[i] = (recentSamples[start + i] - mean) * SQRT_HANN[i];
        }
        fft512(re, im, false);

        // Log-spaced bins spanning ~50 Hz (bin 2) to ~4000 Hz (bin 128)
        double minF = 50.0;
        double maxF = 4000.0;
        double df = (double) SR / N_FFT; // 31.25 Hz
        for (int b = 0; b < 16; b++) {
            double fLo = minF * Math.pow(maxF / minF, b / 16.0);
            double fHi = minF * Math.pow(maxF / minF, (b + 1) / 16.0);
            int kLo = Math.max(1, (int) Math.floor(fLo / df));
            int kHi = Math.min(N_BINS - 1, Math.max(kLo, (int) Math.ceil(fHi / df)));
            double maxMag = 0.0;
            for (int k = kLo; k <= kHi; k++) {
                double m = Math.hypot(re[k], im[k]);
                if (m > maxMag) maxMag = m;
            }
            // Map dB range [-55, 0] relative to N_FFT/2 into [0, 1]
            double db = 20.0 * Math.log10(maxMag / (N_FFT * 0.25) + 1e-6);
            float norm = (float) ((db + 55.0) / 55.0);
            bands[b] = Math.max(0.05f, Math.min(1f, norm));
        }
        return bands;
    }

    public static float computeDynamicContrastDb(float[] samples) {
        if (samples == null || samples.length < 800) return 0f;
        int win = 800; // 50ms frames
        int n = samples.length / win;
        float[] rms = new float[n];
        for (int i = 0; i < n; i++) {
            double s = 0;
            int off = i * win;
            for (int j = 0; j < win; j++) {
                float v = samples[off + j];
                s += v * v;
            }
            rms[i] = (float) Math.sqrt(s / win);
        }
        java.util.Arrays.sort(rms);
        float q10 = rms[Math.max(0, (int) (n * 0.10))];
        float q90 = rms[Math.min(n - 1, (int) (n * 0.90))];
        return (float) (20.0 * Math.log10((q90 + 1e-7) / (q10 + 1e-7)));
    }

    public static float computeQuietNoiseAttenuationDb(float[] raw, float[] pure) {
        if (raw == null || pure == null || raw.length < 800) return 0f;
        int win = 800;
        int n = Math.min(raw.length, pure.length) / win;
        float[] rRaw = new float[n];
        float[] rPure = new float[n];
        for (int i = 0; i < n; i++) {
            double s1 = 0, s2 = 0;
            int off = i * win;
            for (int j = 0; j < win; j++) {
                s1 += raw[off + j] * raw[off + j];
                s2 += pure[off + j] * pure[off + j];
            }
            rRaw[i] = (float) Math.sqrt(s1 / win);
            rPure[i] = (float) Math.sqrt(s2 / win);
        }
        java.util.Arrays.sort(rRaw);
        java.util.Arrays.sort(rPure);
        float q20Raw = rRaw[Math.max(0, (int) (n * 0.20))];
        float q20Pure = rPure[Math.max(0, (int) (n * 0.20))];
        return (float) (20.0 * Math.log10((q20Raw + 1e-7) / (q20Pure + 1e-7)));
    }

    /**
     * In-place Radix-2 Cooley-Tukey 512-point complex FFT / iFFT.
     */
    public static void fft512(float[] re, float[] im, boolean inverse) {
        for (int i = 0; i < N_FFT; i++) {
            int j = BIT_REV[i];
            if (i < j) {
                float tr = re[i]; re[i] = re[j]; re[j] = tr;
                float ti = im[i]; im[i] = im[j]; im[j] = ti;
            }
        }
        for (int len = 2; len <= N_FFT; len <<= 1) {
            int half = len >> 1;
            int step = N_FFT / len;
            for (int i = 0; i < N_FFT; i += len) {
                for (int k = 0; k < half; k++) {
                    int idx = k * step;
                    float wr = COS_TABLE[idx];
                    float wi = inverse ? -SIN_TABLE[idx] : SIN_TABLE[idx];
                    int p = i + k;
                    int q = p + half;
                    float tr = wr * re[q] - wi * im[q];
                    float ti = wr * im[q] + wi * re[q];
                    re[q] = re[p] - tr;
                    im[q] = im[p] - ti;
                    re[p] += tr;
                    im[p] += ti;
                }
            }
        }
        if (inverse) {
            float invN = 1f / N_FFT;
            for (int i = 0; i < N_FFT; i++) {
                re[i] *= invN;
                im[i] *= invN;
            }
        }
    }


    /**
     * Downsamples an audio buffer into a fixed number of display points preserving peak polarity.
     */
    public static float[] downsampleWaveform(float[] samples, int targetPoints) {
        float[] out = new float[targetPoints];
        if (samples == null || samples.length == 0 || targetPoints <= 0) return out;
        int len = samples.length;
        for (int i = 0; i < targetPoints; i++) {
            int start = (int) ((long) i * len / targetPoints);
            int end = Math.max(start + 1, (int) ((long) (i + 1) * len / targetPoints));
            end = Math.min(len, end);
            float maxAbs = 0f;
            float signedPeak = 0f;
            for (int j = start; j < end; j++) {
                float v = samples[j];
                float av = Math.abs(v);
                if (av > maxAbs) {
                    maxAbs = av;
                    signedPeak = v;
                }
            }
            out[i] = Math.max(-1f, Math.min(1f, signedPeak * 1.8f));
        }
        return out;
    }

    /**
     * Breathing envelope measured from the sound: loudness over time, smoothed over
     * 0.3 s and scaled to [0, 1]. Breaths show as hills, pauses as valleys.
     * This is measured, not drawn from a formula.
     */
    public static float[] computeBreathEnvelope(float[] samples, int targetPoints) {
        float[] out = new float[Math.max(0, targetPoints)];
        if (samples == null || samples.length < 1600 || targetPoints <= 0) return out;
        int block = 800; // 50 ms
        int n = samples.length / block;
        float[] env = new float[n];
        for (int i = 0; i < n; i++) {
            double s = 0;
            for (int j = 0; j < block; j++) {
                float v = samples[i * block + j];
                s += v * v;
            }
            env[i] = (float) Math.sqrt(s / block);
        }
        float[] smooth = new float[n];
        int half = 3; // +-150 ms
        for (int i = 0; i < n; i++) {
            double acc = 0;
            int cnt = 0;
            for (int k = i - half; k <= i + half; k++) {
                if (k >= 0 && k < n) {
                    acc += env[k];
                    cnt++;
                }
            }
            smooth[i] = (float) (acc / cnt);
        }
        float lo = Float.MAX_VALUE, hi = 0f;
        for (float v : smooth) {
            lo = Math.min(lo, v);
            hi = Math.max(hi, v);
        }
        float span = Math.max(1e-9f, hi - lo);
        for (int i = 0; i < targetPoints; i++) {
            int idx = Math.min(n - 1, (int) ((long) i * n / targetPoints));
            out[i] = (smooth[idx] - lo) / span;
        }
        return out;
    }

    /**
     * Breathing rate in breaths per minute from the envelope's repeating pattern
     * (autocorrelation, periods 1.5 s to 7.5 s). Returns -1 when the pattern is not clear
     * enough or the recording is shorter than 8 s, so the app shows "--" instead of a guess.
     */
    public static int measureBreathRateRpm(float[] samples) {
        if (samples == null || samples.length < SR * 8) return -1;
        int block = 800; // 50 ms -> 20 envelope points per second
        int n = samples.length / block;
        double[] env = new double[n];
        double mean = 0;
        for (int i = 0; i < n; i++) {
            double s = 0;
            for (int j = 0; j < block; j++) {
                float v = samples[i * block + j];
                s += v * v;
            }
            env[i] = Math.sqrt(s / block);
            mean += env[i];
        }
        mean /= n;
        double var = 0;
        for (int i = 0; i < n; i++) {
            env[i] -= mean;
            var += env[i] * env[i];
        }
        if (var <= 1e-12) return -1;
        int minLag = 30, maxLag = Math.min(150, n / 2); // 1.5 s .. 7.5 s
        double best = 0;
        int bestLag = -1;
        for (int lag = minLag; lag <= maxLag; lag++) {
            double c = 0;
            for (int i = 0; i + lag < n; i++) c += env[i] * env[i + lag];
            c /= var * (n - lag) / n;
            if (c > best) {
                best = c;
                bestLag = lag;
            }
        }
        if (bestLag < 0 || best < 0.3) return -1;
        return (int) Math.round(60.0 / (bestLag * 0.05));
    }
}
