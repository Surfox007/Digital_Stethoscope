package com.spondon.lungdenoiser.data;

import android.content.Context;
import android.content.SharedPreferences;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.spondon.lungdenoiser.esp32.Esp32Config;
import com.spondon.lungdenoiser.model.PatientRecord;
import com.spondon.lungdenoiser.model.RecordingItem;

import java.io.File;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Persistent storage for audio recordings, pure denoised WAV files, patients, and ESP32 settings.
 */
public class AppRepository {

    private static final String PREF_NAME = "spondon_store_v1";
    private static final String KEY_RECORDINGS = "recordings_json";
    private static final String KEY_PATIENTS = "patients_json";
    private static final String KEY_ESP_CONFIG = "esp_config_json";

    private static AppRepository instance;
    private final SharedPreferences prefs;
    private final Gson gson = new Gson();
    private final File recordingsDir;

    private final List<RecordingItem> recordings = new ArrayList<>();
    private final List<PatientRecord> patients = new ArrayList<>();

    private AppRepository(Context context) {
        Context appCtx = context.getApplicationContext();
        prefs = appCtx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        recordingsDir = new File(appCtx.getFilesDir(), "recordings");
        if (!recordingsDir.exists()) {
            recordingsDir.mkdirs();
        }
        load();
    }

    public static synchronized AppRepository getInstance(Context context) {
        if (instance == null) {
            instance = new AppRepository(context);
        }
        return instance;
    }

    private void load() {
        String recJson = prefs.getString(KEY_RECORDINGS, null);
        if (recJson != null) {
            Type t = new TypeToken<List<RecordingItem>>() {}.getType();
            List<RecordingItem> parsed = gson.fromJson(recJson, t);
            if (parsed != null) recordings.addAll(parsed);
        }

        String patJson = prefs.getString(KEY_PATIENTS, null);
        if (patJson != null) {
            Type t = new TypeToken<List<PatientRecord>>() {}.getType();
            List<PatientRecord> parsed = gson.fromJson(patJson, t);
            if (parsed != null) patients.addAll(parsed);
        }
    }

    private synchronized void saveRecordings() {
        prefs.edit().putString(KEY_RECORDINGS, gson.toJson(recordings)).apply();
    }

    private synchronized void savePatients() {
        prefs.edit().putString(KEY_PATIENTS, gson.toJson(patients)).apply();
    }

    public File getAudioFile(String fileName) {
        if (fileName == null) return null;
        return new File(recordingsDir, fileName);
    }

    public String createAudioFileName(String prefix) {
        return prefix + "_" + UUID.randomUUID().toString().substring(0, 8) + ".wav";
    }

    public synchronized List<RecordingItem> getAllRecordings() {
        List<RecordingItem> copy = new ArrayList<>(recordings);
        Collections.sort(copy, (a, b) -> Long.compare(b.timestampMs, a.timestampMs));
        return copy;
    }

    public synchronized void addOrUpdateRecording(RecordingItem item) {
        for (int i = 0; i < recordings.size(); i++) {
            if (recordings.get(i).id.equals(item.id)) {
                recordings.set(i, item);
                saveRecordings();
                return;
            }
        }
        recordings.add(0, item);
        saveRecordings();
    }

    public synchronized void renameRecording(String id, String newTitle) {
        for (RecordingItem item : recordings) {
            if (item.id.equals(id)) {
                item.title = newTitle;
                break;
            }
        }
        saveRecordings();
    }

    public synchronized void assignRecordingToPatient(String recordingId, String patientId) {
        for (RecordingItem item : recordings) {
            if (item.id.equals(recordingId)) {
                item.patientId = patientId;
                break;
            }
        }
        saveRecordings();
    }

    public synchronized void deleteRecording(String id) {
        for (int i = 0; i < recordings.size(); i++) {
            RecordingItem r = recordings.get(i);
            if (r.id.equals(id)) {
                if (r.rawFileName != null) getAudioFile(r.rawFileName).delete();
                if (r.pureFileName != null) getAudioFile(r.pureFileName).delete();
                recordings.remove(i);
                break;
            }
        }
        saveRecordings();
    }

    public synchronized List<PatientRecord> getAllPatients() {
        List<PatientRecord> copy = new ArrayList<>(patients);
        Collections.sort(copy, (a, b) -> Long.compare(b.createdAtMs, a.createdAtMs));
        return copy;
    }

    public synchronized PatientRecord findPatient(String patientId) {
        if (patientId == null) return null;
        for (PatientRecord p : patients) {
            if (p.id.equals(patientId)) return p;
        }
        return null;
    }

    public synchronized List<RecordingItem> getRecordingsForPatient(String patientId) {
        List<RecordingItem> out = new ArrayList<>();
        for (RecordingItem r : getAllRecordings()) {
            if (patientId.equals(r.patientId)) {
                out.add(r);
            }
        }
        return out;
    }

    public synchronized void addPatient(PatientRecord patient) {
        patients.add(0, patient);
        savePatients();
    }

    public synchronized void deletePatient(String patientId) {
        for (int i = 0; i < patients.size(); i++) {
            if (patients.get(i).id.equals(patientId)) {
                patients.remove(i);
                break;
            }
        }
        for (RecordingItem r : recordings) {
            if (patientId.equals(r.patientId)) {
                r.patientId = null;
            }
        }
        savePatients();
        saveRecordings();
    }

    public synchronized Esp32Config getEsp32Config() {
        String json = prefs.getString(KEY_ESP_CONFIG, null);
        if (json == null) return new Esp32Config();
        Esp32Config cfg = gson.fromJson(json, Esp32Config.class);
        return cfg != null ? cfg : new Esp32Config();
    }

    public synchronized void saveEsp32Config(Esp32Config cfg) {
        prefs.edit().putString(KEY_ESP_CONFIG, gson.toJson(cfg)).apply();
    }
}
