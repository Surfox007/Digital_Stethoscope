package com.spondon.lungdenoiser.audio;

import java.util.Arrays;

/**
 * In the app this class supplies the noise-profile gain (computeGain), which the engine combines
 * with the U-Net mask (see LungDenoiserEngine.denoise). process() is the stand-alone version.
 *
 * Removes steady electrical hiss (mic amplifier noise, ADC noise, power-supply noise).
 *
 * The hiss is the same all the time, even with the mic covered. So we learn its spectrum
 * (how loud it is at each frequency) and remove that amount from every moment of the
 * recording. Lung sound that is louder than the hiss is kept.
 *
 * Steps:
 *   1. Noise spectrum: either a saved "noise profile" (3 s recorded with the mic covered),
 *      or an automatic estimate from the quietest 15% of the recording (breath pauses).
 *   2. Gain per time-frequency cell with a decision-directed Wiener filter
 *      (Ephraim-Malah style). This avoids the "musical noise" chirps of plain subtraction.
 *   3. Smooth the gain across neighbouring frequencies, keep a small floor so the result
 *      does not sound unnatural.
 *   4. Keep the lung/heart band (about 55 Hz to 1.8 kHz), fade to zero by 2.5 kHz.
 *      Lung sounds have almost no energy above 2.5 kHz, but hiss does.
 *
 * Tested in Python (same maths) on a synthetic breath sound with added white hiss:
 * hiss in breath pauses dropped by 26 to 44 dB (Light to Strong). Hiss that sits under
 * a breath, in the same 70-1800 Hz band, can only be reduced a little (1 to 2 dB better
 * than a plain band-pass filter). That part needs the firmware and hardware fixes.
 *
 * Automatic mode needs breath pauses. With nonstop breathing and no pauses it takes some
 * breath for noise and makes the sound thinner. A saved noise profile avoids that.
 */
public final class HissRemover {

    public enum Strength {
        LIGHT(1.0f, 0.10f),     // floor -20 dB, most natural
        NORMAL(1.6f, 0.03f),    // floor -30 dB, default
        STRONG(2.5f, 0.012f);   // floor -38 dB, quietest pauses, breath sounds a bit thinner

        final float overSubtraction;
        final float gainFloor;

        Strength(float overSubtraction, float gainFloor) {
            this.overSubtraction = overSubtraction;
            this.gainFloor = gainFloor;
        }

        public static Strength fromIndex(int i) {
            Strength[] all = values();
            return all[Math.max(0, Math.min(all.length - 1, i))];
        }
    }

    /** Fraction of the quietest frames used for the automatic noise estimate. */
    private static final float QUIET_FRACTION = 0.15f;
    /** Decision-directed smoothing factor. Higher = smoother, fewer artifacts. */
    private static final float DD_ALPHA = 0.98f;

    private static final float BAND_LOW_ZERO_HZ = 40f;
    private static final float BAND_LOW_FULL_HZ = 70f;
    private static final float BAND_HIGH_FULL_HZ = 1800f;
    private static final float BAND_HIGH_ZERO_HZ = 2500f;

    private static final float[] BAND_WEIGHT = buildBandWeight();

    private HissRemover() {}

    /**
     * Learns the hiss spectrum from a clip with no lung sound (mic covered or chestpiece still).
     * Input is raw audio in [-1, 1] at 16 kHz. Returns mean power per FFT bin (257 values),
     * or null if the clip is too short.
     */
    public static float[] noiseProfileFromClip(float[] rawNoiseClip) {
        if (rawNoiseClip == null || rawNoiseClip.length < AudioDSP.N_FFT * 4) return null;
        float[] proc = AudioDSP.preprocessWave(rawNoiseClip);
        AudioDSP.StftData stft = AudioDSP.stft(proc);
        int nf = stft.numFrames;
        // Skip the first 0.2 s: the 45 Hz high-pass filter is still settling there.
        int skip = Math.min(nf / 4, (int) (0.2f * AudioDSP.SR / AudioDSP.HOP));
        float[] psd = new float[AudioDSP.N_BINS];
        int count = nf - skip;
        if (count <= 0) return null;
        for (int f = 0; f < AudioDSP.N_BINS; f++) {
            double sum = 0;
            float[] mag = stft.mag[f];
            for (int t = skip; t < nf; t++) sum += (double) mag[t] * mag[t];
            psd[f] = (float) (sum / count);
        }
        return psd;
    }

    /** Automatic noise estimate: mean power per bin over the quietest frames of the recording. */
    public static float[] estimateNoiseFromQuietFrames(AudioDSP.StftData stft) {
        int nf = stft.numFrames;
        float[] psd = new float[AudioDSP.N_BINS];
        if (nf == 0) return psd;

        // Frame energy over 62 Hz to 4 kHz (bins 2..127)
        final float[] energy = new float[nf];
        for (int t = 0; t < nf; t++) {
            double e = 0;
            for (int f = 2; f < 128; f++) {
                float m = stft.mag[f][t];
                e += (double) m * m;
            }
            energy[t] = (float) e;
        }
        // Ignore digital silence (zero padding, muted starts). Those frames have no hiss in
        // them, so using them would make the hiss look far quieter than it is.
        float[] sortedEnergy = energy.clone();
        Arrays.sort(sortedEnergy);
        float silenceLimit = sortedEnergy[nf / 2] * 1e-4f;
        int valid = 0;
        for (int t = 0; t < nf; t++) if (energy[t] > silenceLimit) valid++;
        Integer[] order = new Integer[valid > 0 ? valid : nf];
        int fill = 0;
        for (int t = 0; t < nf; t++) {
            if (valid == 0 || energy[t] > silenceLimit) order[fill++] = t;
        }
        Arrays.sort(order, (a, b) -> Float.compare(energy[a], energy[b]));
        int k = Math.max(4, Math.min(order.length, (int) (order.length * QUIET_FRACTION)));
        k = Math.min(k, order.length);

        for (int f = 0; f < AudioDSP.N_BINS; f++) {
            double sum = 0;
            float[] mag = stft.mag[f];
            for (int i = 0; i < k; i++) {
                float m = mag[order[i]];
                sum += (double) m * m;
            }
            psd[f] = (float) (sum / k);
        }
        return psd;
    }

    /**
     * Removes hiss from an already pre-processed signal (DC removed, 45 Hz high-pass).
     *
     * @param preprocessed  output of {@link AudioDSP#preprocessWave(float[])}
     * @param noiseProfile  saved noise power per bin (257 values), or null for automatic
     * @param strength      how hard to remove noise
     */
    public static float[] process(float[] preprocessed, float[] noiseProfile, Strength strength) {
        if (preprocessed == null || preprocessed.length < AudioDSP.N_FFT) {
            return preprocessed == null ? new float[0] : preprocessed.clone();
        }
        AudioDSP.StftData stft = AudioDSP.stft(preprocessed);
        int nf = stft.numFrames;
        int nb = AudioDSP.N_BINS;
        float[] noise = (noiseProfile != null && noiseProfile.length == nb)
                ? noiseProfile
                : estimateNoiseFromQuietFrames(stft);
        float[][] gain = computeGain(stft, noise, strength);
        float[][] cleanRe = new float[nb][nf];
        float[][] cleanIm = new float[nb][nf];
        for (int f = 0; f < nb; f++) {
            for (int t = 0; t < nf; t++) {
                cleanRe[f][t] = stft.real[f][t] * gain[f][t];
                cleanIm[f][t] = stft.imag[f][t] * gain[f][t];
            }
        }
        return AudioDSP.istftCola(cleanRe, cleanIm, nf, preprocessed.length);
    }

    /**
     * Gain per time-frequency cell, [257][frames], already multiplied by the lung band weight.
     *
     * @param noise noise power per bin (257 values), from a profile or an automatic estimate
     */
    public static float[][] computeGain(AudioDSP.StftData stft, float[] noise, Strength strength) {
        if (strength == null) strength = Strength.NORMAL;
        int nf = stft.numFrames;
        int nb = AudioDSP.N_BINS;
        float[] lambda = new float[nb];
        for (int f = 0; f < nb; f++) {
            lambda[f] = Math.max(1e-12f, noise[f] * strength.overSubtraction);
        }
        float gmin = strength.gainFloor;
        float[] prevClean = new float[nb];   // |G * X|^2 of the previous frame
        float[] g = new float[nb];
        float[][] out = new float[nb][nf];

        for (int t = 0; t < nf; t++) {
            for (int f = 0; f < nb; f++) {
                float m = stft.mag[f][t];
                float power = m * m;
                float gamma = power / lambda[f];                        // a posteriori SNR
                float xi = DD_ALPHA * prevClean[f] / lambda[f]
                        + (1f - DD_ALPHA) * Math.max(gamma - 1f, 0f);   // a priori SNR
                float gain = xi / (1f + xi);                            // Wiener gain
                g[f] = Math.max(gain, gmin);
                prevClean[f] = g[f] * g[f] * power;
            }
            for (int f = 0; f < nb; f++) {
                float smooth;
                if (f == 0 || f == nb - 1) {
                    smooth = g[f];
                } else {
                    smooth = 0.25f * g[f - 1] + 0.5f * g[f] + 0.25f * g[f + 1];
                }
                out[f][t] = Math.max(smooth, gmin) * BAND_WEIGHT[f];
            }
        }
        return out;
    }

    /**
     * Hiss loudness of a noise profile in dB full scale (0 dB = loudest possible signal).
     * Lower is better. Use it to compare hardware fixes: record a profile, change one thing,
     * record again with the same gain screw setting, and compare.
     */
    public static float hissLevelDbfs(float[] profile, float profileGainDb) {
        if (profile == null) return Float.NaN;
        double sum = 0;
        for (int f = 1; f < AudioDSP.N_BINS - 1; f++) sum += 2.0 * profile[f];
        // sqrt-Hann window: sum of w^2 = N/2. Parseval: variance = sum|X|^2 / (N * sum w^2)
        double variance = sum / ((double) AudioDSP.N_FFT * (AudioDSP.N_FFT / 2.0));
        return (float) (10.0 * Math.log10(variance + 1e-20) - profileGainDb);
    }

    /** Scales a noise profile recorded at one app gain to another app gain. */
    public static float[] scaleProfileForGain(float[] profile, float profileGainDb, float currentGainDb) {
        if (profile == null) return null;
        float scale = (float) Math.pow(10.0, (currentGainDb - profileGainDb) / 10.0); // power ratio
        float[] out = new float[profile.length];
        for (int i = 0; i < profile.length; i++) out[i] = profile[i] * scale;
        return out;
    }

    /** Band weight per FFT bin: 0 below 40 Hz, 1 from 70 Hz to 1.8 kHz, 0 above 2.5 kHz. */
    public static float bandWeight(int bin) {
        return BAND_WEIGHT[bin];
    }

    private static float[] buildBandWeight() {
        float[] w = new float[AudioDSP.N_BINS];
        double df = (double) AudioDSP.SR / AudioDSP.N_FFT;
        for (int f = 0; f < AudioDSP.N_BINS; f++) {
            double hz = f * df;
            double v;
            if (hz < BAND_LOW_ZERO_HZ) {
                v = 0;
            } else if (hz < BAND_LOW_FULL_HZ) {
                v = 0.5 - 0.5 * Math.cos(Math.PI * (hz - BAND_LOW_ZERO_HZ) / (BAND_LOW_FULL_HZ - BAND_LOW_ZERO_HZ));
            } else if (hz <= BAND_HIGH_FULL_HZ) {
                v = 1;
            } else if (hz < BAND_HIGH_ZERO_HZ) {
                v = 0.5 + 0.5 * Math.cos(Math.PI * (hz - BAND_HIGH_FULL_HZ) / (BAND_HIGH_ZERO_HZ - BAND_HIGH_FULL_HZ));
            } else {
                v = 0;
            }
            w[f] = (float) v;
        }
        return w;
    }
}
