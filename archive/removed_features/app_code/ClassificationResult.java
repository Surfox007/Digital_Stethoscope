package com.spondon.lungdenoiser.model;

/**
 * Output of the binary lung sound classifier (lung_sound_classifier.onnx).
 *
 * Normal   = normal breath sounds.
 * Critical = adventitious (abnormal) sounds: wheezes (continuous) and/or crackles (discontinuous).
 *
 * This is a screening aid for a clinician, not a diagnosis.
 */
public class ClassificationResult {
    /** Probabilities in [0, 1]; they add up to 1. */
    public float normalProb;
    public float criticalProb;

    /** Probability above which a recording is flagged as Critical. */
    public static final float CRITICAL_THRESHOLD = 0.63f;   // chosen on the validation set (ml/evaluate.py)

    public ClassificationResult() {}

    public ClassificationResult(float normalProb, float criticalProb) {
        this.normalProb = normalProb;
        this.criticalProb = criticalProb;
    }

    public boolean isCritical() {
        return criticalProb >= CRITICAL_THRESHOLD;
    }

    /** "Normal" or "Critical". */
    public String getLabel() {
        return isCritical() ? "Critical" : "Normal";
    }

    /** Confidence of the shown label, 50-100 %. */
    public int getConfidencePercent() {
        return Math.round(Math.max(normalProb, criticalProb) * 100f);
    }

    public int getNormalPercent() {
        return Math.round(normalProb * 100f);
    }

    public int getCriticalPercent() {
        return Math.round(criticalProb * 100f);
    }
}
