package com.spondon.lungdenoiser.model;

public class RecordingItem {
    public String id;
    public String title;
    public String placement; // chest position, or "Imported"
    public long timestampMs;
    public double durationSec;
    public String rawFileName;
    public String pureFileName;
    public boolean isDenoised;
    public String patientId; // nullable if unassigned

    /** How much quieter the quiet parts became after cleaning, in dB. */
    public float noiseReductionDb;
    public String sourceType; // ESP32-S3 WiFi, Uploaded Audio, Dataset Sample
}
