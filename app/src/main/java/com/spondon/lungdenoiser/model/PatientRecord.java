package com.spondon.lungdenoiser.model;

public class PatientRecord {
    public String id;
    public String name;
    public int age;
    public String sex;
    public String notes;
    public long createdAtMs;

    public String getInitials() {
        if (name == null || name.trim().isEmpty()) return "?";
        String[] parts = name.trim().split("\\s+");
        if (parts.length == 1) {
            return parts[0].substring(0, Math.min(2, parts[0].length())).toUpperCase();
        }
        return (parts[0].substring(0, 1) + parts[parts.length - 1].substring(0, 1)).toUpperCase();
    }
}
