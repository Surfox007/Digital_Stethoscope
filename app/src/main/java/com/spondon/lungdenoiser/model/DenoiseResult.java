package com.spondon.lungdenoiser.model;

public class DenoiseResult {
    public float[] rawProcessed;
    public float[] pureLung;
    public float dynamicContrastBeforeDb;
    public float dynamicContrastAfterDb;
    public float noiseAttenuationDb;
    public long inferenceTimeMs;
}
