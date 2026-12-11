package com.spondon.lungdenoiser.ui;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.slider.Slider;
import com.spondon.lungdenoiser.MainActivity;
import com.spondon.lungdenoiser.R;
import com.spondon.lungdenoiser.audio.AudioDSP;
import com.spondon.lungdenoiser.audio.AudioFileDecoder;
import com.spondon.lungdenoiser.audio.AudioPlayerManager;
import com.spondon.lungdenoiser.audio.LungDenoiserEngine;
import com.spondon.lungdenoiser.audio.WavIO;
import com.spondon.lungdenoiser.data.AppRepository;
import com.spondon.lungdenoiser.esp32.Esp32Config;
import com.spondon.lungdenoiser.esp32.Esp32WifiManager;
import com.spondon.lungdenoiser.model.DenoiseResult;
import com.spondon.lungdenoiser.model.RecordingItem;

import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public class LiveAudioFragment extends Fragment {

    private static final double TARGET_DURATION_SEC = 20.0;
    private static final int ENVELOPE_POINTS = 240;

    // Pill styles for status chips
    private static final int PILL_NEUTRAL = 0;
    private static final int PILL_PRIMARY = 1;
    private static final int PILL_SUCCESS = 2;
    private static final int PILL_WARNING = 3;
    private static final int PILL_DANGER = 4;

    private TextView tvSignalDb;
    private TextView tvEspStatusTitle;
    private TextView tvEspStatusSub;
    private MaterialButton btnConnectEsp;
    private MaterialButton btnLoadDemoSample;

    private TextView chipPosLeftUpper;
    private TextView chipPosRightUpper;
    private TextView chipPosLowerBase;

    private TextView tvRecordTimer;
    private TextView tvRecordHint;
    private MaterialButton btnRecord;
    private ProgressBar progressRecord20s;
    private TextView tvGainLabel;
    private Slider sliderGain;

    private TextView tvGraphBadge;
    private TextView chipGraphPure;
    private TextView chipGraphRaw;
    private TextView chipGraphCompare;
    private AcousticGraphView acousticGraphView;
    private TextView chipSpecPure;
    private TextView chipSpecRaw;
    private SpectrogramView liveSpectrogramView;
    private TextView tvBreathRate;
    private TextView chipPpgPure;
    private TextView chipPpgRaw;
    private TextView chipPpgCompare;
    private BreathEnvelopeView breathEnvelopeView;

    private TextView tvMlRecognitionPill;
    private TextView tvDenoiseSummary;
    private ProgressBar progressDenoise;
    private MaterialButton btnRemoveNoise;

    private LinearLayout layoutPlayerPanel;
    private TextView chipTrackPure;
    private TextView chipTrackRaw;
    private SeekBar seekAudio;
    private TextView tvPlayerCurrent;
    private TextView tvPlayerTotal;
    private MaterialButton btnSkipBack;
    private MaterialButton btnPlayPause;
    private MaterialButton btnSkipForward;
    private MaterialButton btnStopPlayback;
    private TextView chipSpeed05;
    private TextView chipSpeed10;
    private TextView chipSpeed15;
    private TextView chipLoop;

    private AppRepository repo;
    private Esp32WifiManager wifiManager;
    private String selectedPlacement = "Left Upper";
    private float currentGainDb = 8f;

    private final List<Float> streamPreviewBuffer = new ArrayList<>();
    private float[] capturedRawSamples;
    private float[] rawProcessedSamples;
    private float[] extractedPureSamples;
    private float[] rawEnvelope;
    private float[] pureEnvelope;
    private File lastRawFile;
    private File lastPureFile;
    private String lastSourceType = "ESP32-S3 WiFi";

    private double currentAudioDurationSec = TARGET_DURATION_SEC;
    private boolean playPureTrack = false;
    private int pendingSeekMs = 0;
    private boolean userDraggingSeek = false;

    private final ActivityResultLauncher<String[]> wifiPermLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), res -> connectEsp32());

    private final ActivityResultLauncher<String[]> uploadAudioLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null) loadUploadedAudioUri(uri);
            });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_live_audio, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        repo = AppRepository.getInstance(requireContext());
        wifiManager = new Esp32WifiManager(requireContext());

        tvSignalDb = view.findViewById(R.id.tvSignalDb);
        tvEspStatusTitle = view.findViewById(R.id.tvEspStatusTitle);
        tvEspStatusSub = view.findViewById(R.id.tvEspStatusSub);
        btnConnectEsp = view.findViewById(R.id.btnConnectEsp);
        MaterialButton btnUploadAudio = view.findViewById(R.id.btnUploadAudio);
        btnLoadDemoSample = view.findViewById(R.id.btnLoadDemoSample);

        chipPosLeftUpper = view.findViewById(R.id.chipPosLeftUpper);
        chipPosRightUpper = view.findViewById(R.id.chipPosRightUpper);
        chipPosLowerBase = view.findViewById(R.id.chipPosLowerBase);

        tvRecordTimer = view.findViewById(R.id.tvRecordTimer);
        tvRecordHint = view.findViewById(R.id.tvRecordHint);
        btnRecord = view.findViewById(R.id.btnRecord);
        progressRecord20s = view.findViewById(R.id.progressRecord20s);
        tvGainLabel = view.findViewById(R.id.tvGainLabel);
        sliderGain = view.findViewById(R.id.sliderGain);

        tvGraphBadge = view.findViewById(R.id.tvGraphBadge);
        chipGraphPure = view.findViewById(R.id.chipGraphPure);
        chipGraphRaw = view.findViewById(R.id.chipGraphRaw);
        chipGraphCompare = view.findViewById(R.id.chipGraphCompare);
        acousticGraphView = view.findViewById(R.id.acousticGraphView);
        chipSpecPure = view.findViewById(R.id.chipSpecPure);
        chipSpecRaw = view.findViewById(R.id.chipSpecRaw);
        liveSpectrogramView = view.findViewById(R.id.liveSpectrogramView);
        tvBreathRate = view.findViewById(R.id.tvBreathRate);
        chipPpgPure = view.findViewById(R.id.chipPpgPure);
        chipPpgRaw = view.findViewById(R.id.chipPpgRaw);
        chipPpgCompare = view.findViewById(R.id.chipPpgCompare);
        breathEnvelopeView = view.findViewById(R.id.breathEnvelopeView);

        tvMlRecognitionPill = view.findViewById(R.id.tvMlRecognitionPill);
        tvDenoiseSummary = view.findViewById(R.id.tvDenoiseSummary);
        progressDenoise = view.findViewById(R.id.progressDenoise);
        btnRemoveNoise = view.findViewById(R.id.btnRemoveNoise);

        layoutPlayerPanel = view.findViewById(R.id.layoutPlayerPanel);
        chipTrackPure = view.findViewById(R.id.chipTrackPure);
        chipTrackRaw = view.findViewById(R.id.chipTrackRaw);
        seekAudio = view.findViewById(R.id.seekAudio);
        tvPlayerCurrent = view.findViewById(R.id.tvPlayerCurrent);
        tvPlayerTotal = view.findViewById(R.id.tvPlayerTotal);
        btnSkipBack = view.findViewById(R.id.btnSkipBack);
        btnPlayPause = view.findViewById(R.id.btnPlayPause);
        btnSkipForward = view.findViewById(R.id.btnSkipForward);
        btnStopPlayback = view.findViewById(R.id.btnStopPlayback);
        chipSpeed05 = view.findViewById(R.id.chipSpeed05);
        chipSpeed10 = view.findViewById(R.id.chipSpeed10);
        chipSpeed15 = view.findViewById(R.id.chipSpeed15);
        chipLoop = view.findViewById(R.id.chipLoop);

        refreshEspHeader();
        setupPlacementAndGain();
        setupGraphInteractions();
        setupPlayerControls();

        view.findViewById(R.id.btnEspSettings).setOnClickListener(v -> showEspConfigDialog());

        btnConnectEsp.setOnClickListener(v -> {
            if (wifiManager.isConnected()) {
                wifiManager.disconnect(new Esp32WifiManager.ConnectionCallback() {
                    @Override
                    public void onConnected(String d, String ip, int p) {}
                    @Override
                    public void onConnectionFailed(String r) {}
                    @Override
                    public void onDisconnected() {
                        onEspDisconnectedUi();
                    }
                });
            } else {
                ensureWifiPermsAndConnect();
            }
        });

        btnUploadAudio.setOnClickListener(v ->
                uploadAudioLauncher.launch(new String[]{"audio/*", "application/octet-stream"}));

        btnLoadDemoSample.setOnClickListener(v -> showSamplePickerDialog());

        btnRecord.setOnClickListener(v -> {
            if (!wifiManager.isConnected()) {
                Toast.makeText(requireContext(), "Connect the stethoscope over Wi-Fi first", Toast.LENGTH_SHORT).show();
                return;
            }
            if (wifiManager.isRecording()) {
                stopEspRecording();
            } else {
                startEspRecording();
            }
        });

        btnRemoveNoise.setOnClickListener(v -> runMlDenoising());

        view.findViewById(R.id.tvOpenTutorial).setOnClickListener(v -> {
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).navigateToTab(R.id.nav_tutorial);
            }
        });
    }

    private void setupPlacementAndGain() {
        chipPosLeftUpper.setOnClickListener(v -> selectPlacement("Left Upper"));
        chipPosRightUpper.setOnClickListener(v -> selectPlacement("Right Upper"));
        chipPosLowerBase.setOnClickListener(v -> selectPlacement("Lower Base"));

        sliderGain.addOnChangeListener((slider, value, fromUser) -> {
            currentGainDb = value;
            tvGainLabel.setText(String.format(Locale.US, "Microphone gain · +%d dB", Math.round(value)));
        });
    }

    private void setupGraphInteractions() {
        chipGraphPure.setOnClickListener(v -> selectGraphMode(AcousticGraphView.MODE_PURE));
        chipGraphRaw.setOnClickListener(v -> selectGraphMode(AcousticGraphView.MODE_RAW));
        chipGraphCompare.setOnClickListener(v -> selectGraphMode(AcousticGraphView.MODE_COMPARE));

        chipSpecPure.setOnClickListener(v -> selectSpecMode(true));
        chipSpecRaw.setOnClickListener(v -> selectSpecMode(false));

        chipPpgPure.setOnClickListener(v -> selectPpgMode(BreathEnvelopeView.MODE_PURE));
        chipPpgRaw.setOnClickListener(v -> selectPpgMode(BreathEnvelopeView.MODE_RAW));
        chipPpgCompare.setOnClickListener(v -> selectPpgMode(BreathEnvelopeView.MODE_COMPARE));

        acousticGraphView.setOnSeekListener((progress, isFinished) -> handleGraphSeek(progress, isFinished));
        breathEnvelopeView.setOnSeekListener((progress, isFinished) -> handleGraphSeek(progress, isFinished));
    }

    private void handleGraphSeek(float progress, boolean isFinished) {
        int totalMs = Math.max(1, (int) Math.round(currentAudioDurationSec * 1000.0));
        int targetMs = Math.round(progress * totalMs);
        pendingSeekMs = targetMs;
        syncPlayheadUi(targetMs, totalMs);

        AudioPlayerManager pm = AudioPlayerManager.getInstance();
        if (pm.isActiveTag(getActiveTrackTag())) {
            pm.seekTo(targetMs);
        } else if (isFinished) {
            startPlaybackFrom(targetMs);
        }
    }

    private void setupPlayerControls() {
        chipTrackPure.setOnClickListener(v -> selectPlaybackTrack(true));
        chipTrackRaw.setOnClickListener(v -> selectPlaybackTrack(false));

        btnPlayPause.setOnClickListener(v -> togglePlayPause());
        btnStopPlayback.setOnClickListener(v -> {
            AudioPlayerManager.getInstance().stop();
            pendingSeekMs = 0;
            int totalMs = Math.max(1, (int) Math.round(currentAudioDurationSec * 1000.0));
            syncPlayheadUi(0, totalMs);
            updatePlayPauseButton(false);
        });
        btnSkipBack.setOnClickListener(v -> skipByMs(-2000));
        btnSkipForward.setOnClickListener(v -> skipByMs(2000));

        seekAudio.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!fromUser) return;
                float p = progress / 1000f;
                int totalMs = Math.max(1, (int) Math.round(currentAudioDurationSec * 1000.0));
                int targetMs = Math.round(p * totalMs);
                pendingSeekMs = targetMs;
                syncPlayheadUi(targetMs, totalMs);
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
                userDraggingSeek = true;
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                userDraggingSeek = false;
                float p = seekBar.getProgress() / 1000f;
                int totalMs = Math.max(1, (int) Math.round(currentAudioDurationSec * 1000.0));
                int targetMs = Math.round(p * totalMs);
                pendingSeekMs = targetMs;
                AudioPlayerManager pm = AudioPlayerManager.getInstance();
                if (pm.isActiveTag(getActiveTrackTag())) {
                    pm.seekTo(targetMs);
                } else {
                    startPlaybackFrom(targetMs);
                }
            }
        });

        chipSpeed05.setOnClickListener(v -> setSpeedUi(0.5f));
        chipSpeed10.setOnClickListener(v -> setSpeedUi(1.0f));
        chipSpeed15.setOnClickListener(v -> setSpeedUi(1.5f));

        chipLoop.setOnClickListener(v -> {
            AudioPlayerManager pm = AudioPlayerManager.getInstance();
            boolean next = !pm.isLooping();
            pm.setLooping(next);
            styleChip(chipLoop, next);
            chipLoop.setText(next ? "Loop: On" : "Loop: Off");
        });
    }

    private void selectGraphMode(int mode) {
        if (mode != AcousticGraphView.MODE_RAW && extractedPureSamples == null) {
            Toast.makeText(requireContext(), "Tap Remove Noise first to see the cleaned waveform", Toast.LENGTH_SHORT).show();
            mode = AcousticGraphView.MODE_RAW;
        }
        acousticGraphView.setGraphMode(mode);
        styleChip(chipGraphPure, mode == AcousticGraphView.MODE_PURE);
        styleChip(chipGraphRaw, mode == AcousticGraphView.MODE_RAW);
        styleChip(chipGraphCompare, mode == AcousticGraphView.MODE_COMPARE);
    }

    private void selectSpecMode(boolean pure) {
        if (pure && extractedPureSamples == null) {
            Toast.makeText(requireContext(), "Tap Remove Noise first to see the cleaned spectrogram", Toast.LENGTH_SHORT).show();
            pure = false;
        }
        styleChip(chipSpecPure, pure);
        styleChip(chipSpecRaw, !pure);
        float[] src = pure ? extractedPureSamples : rawProcessedSamples;
        updateLiveSpectrogramAsync(src);
    }

    private void updateLiveSpectrogramAsync(float[] samples) {
        if (samples == null || samples.length < AudioDSP.N_FFT) {
            liveSpectrogramView.setAudioSamples(null);
            return;
        }
        new Thread(() -> {
            liveSpectrogramView.post(() -> {
                if (isAdded()) liveSpectrogramView.setAudioSamples(samples);
            });
        }, "spec-render").start();
    }

    private void selectPpgMode(int mode) {
        if (mode != BreathEnvelopeView.MODE_RAW && pureEnvelope == null) {
            Toast.makeText(requireContext(), "Tap Remove Noise first to see the cleaned PPG", Toast.LENGTH_SHORT).show();
            mode = BreathEnvelopeView.MODE_RAW;
        }
        breathEnvelopeView.setGraphMode(mode);
        styleChip(chipPpgPure, mode == BreathEnvelopeView.MODE_PURE);
        styleChip(chipPpgRaw, mode == BreathEnvelopeView.MODE_RAW);
        styleChip(chipPpgCompare, mode == BreathEnvelopeView.MODE_COMPARE);
        float[] rateSamples = (mode == BreathEnvelopeView.MODE_RAW || extractedPureSamples == null)
                ? rawProcessedSamples : extractedPureSamples;
        updateBreathRatePill(rateSamples);
    }

    private void selectPlaybackTrack(boolean pure) {
        if (pure && (lastPureFile == null || !lastPureFile.exists())) {
            Toast.makeText(requireContext(), "Tap Remove Noise first to play the clean lung sound", Toast.LENGTH_SHORT).show();
            return;
        }
        boolean wasPlaying = AudioPlayerManager.getInstance().isPlaying();
        int curPos = AudioPlayerManager.getInstance().isActiveTag(getActiveTrackTag())
                ? AudioPlayerManager.getInstance().getCurrentPositionMs()
                : pendingSeekMs;
        playPureTrack = pure;
        styleChip(chipTrackPure, pure);
        styleChip(chipTrackRaw, !pure);
        if (wasPlaying) {
            startPlaybackFrom(curPos);
        }
    }

    private void setSpeedUi(float speed) {
        AudioPlayerManager.getInstance().setPlaybackSpeed(speed);
        styleChip(chipSpeed05, Math.abs(speed - 0.5f) < 0.05f);
        styleChip(chipSpeed10, Math.abs(speed - 1.0f) < 0.05f);
        styleChip(chipSpeed15, Math.abs(speed - 1.5f) < 0.05f);
    }

    private String getActiveTrackTag() {
        return playPureTrack ? "live_pure" : "live_raw";
    }

    private File getActiveTrackFile() {
        return playPureTrack ? lastPureFile : lastRawFile;
    }

    private void togglePlayPause() {
        File file = getActiveTrackFile();
        if (file == null || !file.exists()) {
            Toast.makeText(requireContext(), "Audio file unavailable", Toast.LENGTH_SHORT).show();
            return;
        }
        AudioPlayerManager pm = AudioPlayerManager.getInstance();
        String tag = getActiveTrackTag();
        try {
            if (pm.isActiveTag(tag) && pm.isPlaying()) {
                pm.pause();
                pendingSeekMs = pm.getCurrentPositionMs();
                updatePlayPauseButton(false);
            } else if (pm.isActiveTag(tag) && pm.isPaused()) {
                pm.resume();
                updatePlayPauseButton(true);
            } else {
                startPlaybackFrom(pendingSeekMs);
            }
        } catch (Exception e) {
            Toast.makeText(requireContext(), "Playback error: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void startPlaybackFrom(int startMs) {
        File file = getActiveTrackFile();
        if (file == null || !file.exists()) return;
        try {
            AudioPlayerManager.getInstance().playFrom(file, getActiveTrackTag(), startMs, null,
                    new AudioPlayerManager.OnPlaybackProgressListener() {
                        @Override
                        public void onProgress(int positionMs, int durationMs) {
                            if (!isAdded() || userDraggingSeek) return;
                            pendingSeekMs = positionMs;
                            syncPlayheadUi(positionMs, durationMs);
                        }

                        @Override
                        public void onStateChanged(boolean isPlaying, boolean isPaused) {
                            if (!isAdded()) return;
                            updatePlayPauseButton(isPlaying);
                        }

                        @Override
                        public void onCompleted() {
                            if (!isAdded()) return;
                            pendingSeekMs = 0;
                            int totalMs = Math.max(1, (int) Math.round(currentAudioDurationSec * 1000.0));
                            syncPlayheadUi(0, totalMs);
                            updatePlayPauseButton(false);
                        }
                    });
        } catch (Exception e) {
            Toast.makeText(requireContext(), "Playback error: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void skipByMs(int deltaMs) {
        int totalMs = Math.max(1, (int) Math.round(currentAudioDurationSec * 1000.0));
        AudioPlayerManager pm = AudioPlayerManager.getInstance();
        if (pm.isActiveTag(getActiveTrackTag())) {
            int next = Math.max(0, Math.min(totalMs, pm.getCurrentPositionMs() + deltaMs));
            pendingSeekMs = next;
            pm.seekTo(next);
            syncPlayheadUi(next, totalMs);
        } else {
            pendingSeekMs = Math.max(0, Math.min(totalMs, pendingSeekMs + deltaMs));
            syncPlayheadUi(pendingSeekMs, totalMs);
        }
    }

    private void syncPlayheadUi(int posMs, int totalMs) {
        float p = Math.max(0f, Math.min(1f, posMs / (float) Math.max(1, totalMs)));
        acousticGraphView.setPlayheadProgress(p);
        breathEnvelopeView.setPlayheadProgress(p);
        seekAudio.setProgress(Math.round(p * 1000));
        tvPlayerCurrent.setText(formatTimeMs(posMs));
        tvPlayerTotal.setText(formatTimeMs(totalMs));
    }

    private void updatePlayPauseButton(boolean isPlaying) {
        btnPlayPause.setText(isPlaying ? "Pause" : "Play");
        btnPlayPause.setIconResource(isPlaying ? R.drawable.ic_pause : R.drawable.ic_play);
    }

    private String formatTimeMs(int ms) {
        int sec = Math.max(0, ms / 1000);
        return String.format(Locale.US, "%02d:%02d", sec / 60, sec % 60);
    }

    private void refreshEspHeader() {
        Esp32Config cfg = repo.getEsp32Config();
        if (!wifiManager.isConnected()) {
            tvEspStatusSub.setText(String.format(Locale.US, "Wi-Fi target: %s:%d (%s)",
                    cfg.hostIp, cfg.port, cfg.apSsid));
        }
    }

    private void selectPlacement(String placement) {
        selectedPlacement = placement;
        styleChip(chipPosLeftUpper, "Left Upper".equals(placement));
        styleChip(chipPosRightUpper, "Right Upper".equals(placement));
        styleChip(chipPosLowerBase, "Lower Base".equals(placement));
    }

    private void styleChip(TextView chip, boolean selected) {
        chip.setBackgroundResource(selected ? R.drawable.bg_chip_selected : R.drawable.bg_chip_unselected);
        chip.setTextColor(ContextCompat.getColor(requireContext(), selected ? R.color.white : R.color.text_primary));
    }

    /** Sets a status pill's text and calm color style. */
    private void setPill(TextView pill, String text, int style) {
        int bg;
        int fg;
        switch (style) {
            case PILL_PRIMARY:
                bg = R.drawable.bg_pill_primary;
                fg = R.color.brand_primary_dark;
                break;
            case PILL_SUCCESS:
                bg = R.drawable.bg_pill_success;
                fg = R.color.success;
                break;
            case PILL_WARNING:
                bg = R.drawable.bg_pill_warning;
                fg = R.color.warning;
                break;
            case PILL_DANGER:
                bg = R.drawable.bg_pill_danger;
                fg = R.color.danger;
                break;
            default:
                bg = R.drawable.bg_pill_neutral;
                fg = R.color.text_secondary;
                break;
        }
        pill.setText(text);
        pill.setBackgroundResource(bg);
        pill.setTextColor(ContextCompat.getColor(requireContext(), fg));
    }

    private void ensureWifiPermsAndConnect() {
        List<String> needed = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.NEARBY_WIFI_DEVICES)
                    != PackageManager.PERMISSION_GRANTED) {
                needed.add(Manifest.permission.NEARBY_WIFI_DEVICES);
            }
        } else {
            if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION)
                    != PackageManager.PERMISSION_GRANTED) {
                needed.add(Manifest.permission.ACCESS_FINE_LOCATION);
            }
        }
        if (needed.isEmpty()) {
            connectEsp32();
        } else {
            wifiPermLauncher.launch(needed.toArray(new String[0]));
        }
    }

    private void connectEsp32() {
        Esp32Config cfg = repo.getEsp32Config();
        btnConnectEsp.setEnabled(false);
        btnConnectEsp.setText("Connecting…");
        tvEspStatusTitle.setText("Searching for the stethoscope…");

        wifiManager.connect(cfg, new Esp32WifiManager.ConnectionCallback() {
            @Override
            public void onConnected(String deviceInfo, String resolvedIp, int detectedProtocol) {
                if (!isAdded()) return;
                btnConnectEsp.setEnabled(true);
                btnConnectEsp.setText(R.string.btn_disconnect_esp);
                tvEspStatusTitle.setText("Connected: " + deviceInfo);
                tvEspStatusSub.setText("Ready to record 20 s at 16 kHz");
                btnRecord.setEnabled(true);
                tvRecordHint.setText("Place the chest-piece, then tap Start recording (20 s)");
                if (getActivity() instanceof MainActivity) {
                    ((MainActivity) getActivity()).updateTopDeviceBadge(true);
                }
                Toast.makeText(requireContext(), "Stethoscope connected", Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onConnectionFailed(String reason) {
                if (!isAdded()) return;
                btnConnectEsp.setEnabled(true);
                btnConnectEsp.setText(R.string.btn_connect_esp);
                tvEspStatusTitle.setText("Connection failed");
                tvEspStatusSub.setText(reason);
                btnRecord.setEnabled(false);
                if (getActivity() instanceof MainActivity) {
                    ((MainActivity) getActivity()).updateTopDeviceBadge(false);
                }
                new AlertDialog.Builder(requireContext())
                        .setTitle("Stethoscope not found")
                        .setMessage(reason + "\n\nCheck the Wi-Fi settings, or use Upload or Sample to try noise removal without the device.")
                        .setPositiveButton("Configure Wi-Fi", (d, w) -> showEspConfigDialog())
                        .setNegativeButton("OK", null)
                        .show();
            }

            @Override
            public void onDisconnected() {
                if (isAdded()) onEspDisconnectedUi();
            }
        });
    }

    private void onEspDisconnectedUi() {
        btnConnectEsp.setEnabled(true);
        btnConnectEsp.setText(R.string.btn_connect_esp);
        tvEspStatusTitle.setText("Stethoscope disconnected");
        refreshEspHeader();
        btnRecord.setEnabled(false);
        btnRecord.setText(R.string.btn_start_rec);
        tvRecordHint.setText(R.string.record_hint_idle);
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).updateTopDeviceBadge(false);
        }
    }

    private final Esp32WifiManager.RecordingStreamCallback streamCallback = new Esp32WifiManager.RecordingStreamCallback() {
        @Override
        public void onSamplesReceived(float[] newSamples, double totalDurationSec, float liveDb) {
            if (!isAdded()) return;
            setPill(tvSignalDb, String.format(Locale.US, "Signal %.1f dB", liveDb), PILL_PRIMARY);
            int sec = Math.min(20, (int) Math.floor(totalDurationSec));
            tvRecordTimer.setText(String.format(Locale.US, "%02d:%02d / 00:20", sec / 60, sec % 60));
            progressRecord20s.setProgress(Math.min(20000, (int) Math.round(totalDurationSec * 1000.0)));

            for (float s : newSamples) {
                streamPreviewBuffer.add(s);
            }
            while (streamPreviewBuffer.size() > 1600) {
                streamPreviewBuffer.remove(0);
            }
            if (streamPreviewBuffer.size() >= AudioDSP.N_FFT) {
                float[] window = new float[streamPreviewBuffer.size()];
                for (int i = 0; i < window.length; i++) window[i] = streamPreviewBuffer.get(i);
                acousticGraphView.updateSignal(window, AudioDSP.compute16BandSpectrum(window));
            }

            if (totalDurationSec >= TARGET_DURATION_SEC) {
                stopEspRecording();
            }
        }

        @Override
        public void onRecordingFinished(float[] fullAudio, boolean error, String message) {
            if (!isAdded()) return;
            btnRecord.setText(R.string.btn_start_rec);
            setPill(tvGraphBadge, "Captured", PILL_PRIMARY);
            if (error || fullAudio == null || fullAudio.length < 1600) {
                Toast.makeText(requireContext(), message != null ? message : "No audio captured", Toast.LENGTH_LONG).show();
                setPill(tvGraphBadge, "Ready", PILL_NEUTRAL);
                return;
            }
            lastSourceType = "ESP32-S3 WiFi";
            onRawAudioCaptured(fullAudio);
        }
    };

    private void startEspRecording() {
        AudioPlayerManager.getInstance().stop();
        streamPreviewBuffer.clear();
        capturedRawSamples = null;
        rawProcessedSamples = null;
        extractedPureSamples = null;
        rawEnvelope = null;
        pureEnvelope = null;
        pendingSeekMs = 0;
        layoutPlayerPanel.setVisibility(View.GONE);
        btnRemoveNoise.setEnabled(false);
        tvRecordTimer.setText("00:00 / 00:20");
        progressRecord20s.setProgress(0);
        setPill(tvGraphBadge, "Recording", PILL_WARNING);
        breathEnvelopeView.resetIdle();
        liveSpectrogramView.setAudioSamples(null);
        setPill(tvBreathRate, getString(R.string.breath_rate_unknown), PILL_PRIMARY);
        acousticGraphView.setPureWaveColor(false);
        btnRecord.setText(R.string.btn_stop_rec);
        setPill(tvMlRecognitionPill, "Recording", PILL_NEUTRAL);
        wifiManager.startRecording(currentGainDb, streamCallback);
    }

    private void stopEspRecording() {
        wifiManager.stopRecording(streamCallback);
    }

    private void onRawAudioCaptured(float[] rawAudio) {
        AudioPlayerManager.getInstance().stop();
        capturedRawSamples = rawAudio;
        extractedPureSamples = null;
        pendingSeekMs = 0;

        currentAudioDurationSec = rawAudio.length / (double) AudioDSP.SR;
        int sec = (int) Math.round(currentAudioDurationSec);
        tvRecordTimer.setText(String.format(Locale.US, "%02d:%02d / 00:20", sec / 60, sec % 60));
        progressRecord20s.setProgress(Math.min(20000, (int) Math.round(currentAudioDurationSec * 1000.0)));

        rawProcessedSamples = AudioDSP.preprocessWave(rawAudio);
        rawEnvelope = AudioDSP.computeBreathEnvelope(rawProcessedSamples, ENVELOPE_POINTS);
        pureEnvelope = null;

        // Show the raw waveform, raw spectrogram, and raw PPG / breathing envelope immediately
        acousticGraphView.setReviewWaveforms(rawProcessedSamples, null, currentAudioDurationSec);
        selectGraphMode(AcousticGraphView.MODE_RAW);
        selectSpecMode(false);
        breathEnvelopeView.setEnvelopes(rawEnvelope, null, currentAudioDurationSec);
        selectPpgMode(BreathEnvelopeView.MODE_RAW);

        // Save temporary raw WAV so user can play & scrub raw audio from any point
        lastRawFile = repo.getAudioFile(repo.createAudioFileName("tmp_raw"));
        try {
            WavIO.writeWav16kMono(lastRawFile, rawProcessedSamples);
        } catch (Exception ignored) {}

        // Show full player immediately for Raw Audio
        layoutPlayerPanel.setVisibility(View.VISIBLE);
        playPureTrack = false;
        styleChip(chipTrackPure, false);
        styleChip(chipTrackRaw, true);
        int totalMs = Math.max(1, (int) Math.round(currentAudioDurationSec * 1000.0));
        syncPlayheadUi(0, totalMs);
        updatePlayPauseButton(false);

        btnRemoveNoise.setEnabled(true);
        setPill(tvGraphBadge, "Raw audio", PILL_NEUTRAL);
        setPill(tvMlRecognitionPill, "Ready to clean", PILL_NEUTRAL);
        tvDenoiseSummary.setText(R.string.denoise_summary_ready);
    }

    /** Updates the breathing rate pill from the active audio. */
    private void updateBreathRatePill(float[] samples) {
        int rpm = AudioDSP.measureBreathRateRpm(samples);
        setPill(tvBreathRate, rpm > 0
                ? String.format(Locale.US, "Breathing rate ≈ %d /min", rpm)
                : getString(R.string.breath_rate_unknown), PILL_PRIMARY);
    }

    // Runs on-device U-Net denoising on a background thread and saves raw + cleaned WAVs
    private void runMlDenoising() {
        if (capturedRawSamples == null || capturedRawSamples.length == 0) return;
        AudioPlayerManager.getInstance().stop();
        btnRemoveNoise.setEnabled(false);
        progressDenoise.setVisibility(View.VISIBLE);
        progressDenoise.setIndeterminate(false);
        progressDenoise.setProgress(0);
        setPill(tvMlRecognitionPill, "Cleaning", PILL_NEUTRAL);

        float[] inputCopy = capturedRawSamples;
        new Thread(() -> {
            try {
                // Run the ONNX U-Net denoiser and report progress back to the UI bar
                LungDenoiserEngine engine = LungDenoiserEngine.getInstance(requireContext());
                DenoiseResult dr = engine.denoise(inputCopy, (pct, stage) -> {
                    if (!isAdded()) return;
                    requireActivity().runOnUiThread(() -> {
                        progressDenoise.setProgress(pct);
                        tvDenoiseSummary.setText(stage);
                    });
                });

                // Save both raw and cleaned audio as 16 kHz mono WAV files in app storage
                String rawName = repo.createAudioFileName("raw");
                String pureName = repo.createAudioFileName("pure");
                File rawFile = repo.getAudioFile(rawName);
                File pureFile = repo.getAudioFile(pureName);

                WavIO.writeWav16kMono(rawFile, dr.rawProcessed);
                float[] pureToSave = normalizeSafeForPlayback(dr.pureLung);
                WavIO.writeWav16kMono(pureFile, pureToSave);

                RecordingItem item = new RecordingItem();
                item.id = UUID.randomUUID().toString();
                String timeTag = new java.text.SimpleDateFormat("MMM dd, HH:mm", Locale.US)
                        .format(new java.util.Date());
                item.title = "Cleaned · " + selectedPlacement + " (" + timeTag + ")";
                item.placement = selectedPlacement;
                item.timestampMs = System.currentTimeMillis();
                item.durationSec = dr.pureLung.length / (double) AudioDSP.SR;
                item.rawFileName = rawName;
                item.pureFileName = pureName;
                item.isDenoised = true;
                item.sourceType = lastSourceType;
                item.noiseReductionDb = dr.noiseAttenuationDb;
                repo.addOrUpdateRecording(item);

                if (!isAdded()) return;
                requireActivity().runOnUiThread(() -> {
                    progressDenoise.setVisibility(View.GONE);
                    btnRemoveNoise.setEnabled(true);
                    rawProcessedSamples = dr.rawProcessed;
                    extractedPureSamples = pureToSave;
                    lastRawFile = rawFile;
                    lastPureFile = pureFile;
                    currentAudioDurationSec = pureToSave.length / (double) AudioDSP.SR;

                    // Update the waveform, spectrogram, and PPG (raw + cleaned)
                    rawEnvelope = AudioDSP.computeBreathEnvelope(rawProcessedSamples, ENVELOPE_POINTS);
                    pureEnvelope = AudioDSP.computeBreathEnvelope(extractedPureSamples, ENVELOPE_POINTS);
                    acousticGraphView.setReviewWaveforms(rawProcessedSamples, extractedPureSamples, currentAudioDurationSec);
                    selectGraphMode(AcousticGraphView.MODE_PURE);
                    selectSpecMode(true);
                    breathEnvelopeView.setEnvelopes(rawEnvelope, pureEnvelope, currentAudioDurationSec);
                    selectPpgMode(BreathEnvelopeView.MODE_PURE);

                    // Auto-select the cleaned track in the player
                    playPureTrack = true;
                    styleChip(chipTrackPure, true);
                    styleChip(chipTrackRaw, false);
                    pendingSeekMs = 0;
                    int totalMs = Math.max(1, (int) Math.round(currentAudioDurationSec * 1000.0));
                    syncPlayheadUi(0, totalMs);
                    updatePlayPauseButton(false);

                    setPill(tvGraphBadge, "Cleaned", PILL_SUCCESS);
                    setPill(tvMlRecognitionPill, "Cleaned", PILL_SUCCESS);
                    tvDenoiseSummary.setText(String.format(Locale.US,
                            "Noise removed in %d ms · quiet parts −%.1f dB quieter. Saved to Library.",
                            dr.inferenceTimeMs, Math.max(0f, dr.noiseAttenuationDb)));
                    layoutPlayerPanel.setVisibility(View.VISIBLE);
                    if (getActivity() instanceof MainActivity) {
                        ((MainActivity) getActivity()).notifyLibraryUpdated();
                    }
                    Toast.makeText(requireContext(), "Clean lung sound saved to Library", Toast.LENGTH_SHORT).show();
                });
            } catch (Exception e) {
                if (!isAdded()) return;
                requireActivity().runOnUiThread(() -> {
                    progressDenoise.setVisibility(View.GONE);
                    btnRemoveNoise.setEnabled(true);
                    setPill(tvMlRecognitionPill, "Error", PILL_DANGER);
                    tvDenoiseSummary.setText("Processing error: " + e.getMessage());
                });
            }
        }, "ml-denoise").start();
    }

    private float[] normalizeSafeForPlayback(float[] samples) {
        float peak = 0f;
        for (float v : samples) {
            float av = Math.abs(v);
            if (av > peak) peak = av;
        }
        if (peak < 0.002f || peak > 0.78f) return samples;
        // Noise is already removed, so a moderate boost no longer brings it back.
        float gain = Math.min(6.0f, 0.75f / peak);
        float[] out = new float[samples.length];
        for (int i = 0; i < samples.length; i++) {
            out[i] = Math.max(-1f, Math.min(1f, samples[i] * gain));
        }
        return out;
    }

    private void showSamplePickerDialog() {
        String[] labels = {
                "recording_10.wav (noisy analog mic)",
                "recording_6.wav (noisy analog mic)"
        };
        String[] assetPaths = {
                "samples/recording_10.wav",
                "samples/recording_6.wav"
        };
        new AlertDialog.Builder(requireContext())
                .setTitle("Load a sample recording")
                .setItems(labels, (d, idx) -> loadBundledSample(assetPaths[idx], labels[idx]))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void loadBundledSample(String assetPath, String label) {
        new Thread(() -> {
            try (InputStream is = requireContext().getAssets().open(assetPath)) {
                float[] wav = WavIO.readWavStreamAs16kMono(is);
                float g = (float) Math.pow(10.0, currentGainDb / 20.0);
                for (int i = 0; i < wav.length; i++) {
                    wav[i] = Math.max(-1f, Math.min(1f, wav[i] * g));
                }
                if (!isAdded()) return;
                requireActivity().runOnUiThread(() -> {
                    lastSourceType = "Dataset Sample";
                    onRawAudioCaptured(wav);
                    Toast.makeText(requireContext(), "Loaded " + label, Toast.LENGTH_SHORT).show();
                });
            } catch (Exception e) {
                if (isAdded()) {
                    requireActivity().runOnUiThread(() ->
                            Toast.makeText(requireContext(), "Sample load error: " + e.getMessage(), Toast.LENGTH_SHORT).show());
                }
            }
        }).start();
    }

    private void loadUploadedAudioUri(Uri uri) {
        Toast.makeText(requireContext(), "Loading uploaded audio…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try {
                float[] wav = AudioFileDecoder.decodeUriTo16kMono(requireContext(), uri);
                if (wav == null || wav.length < 400) {
                    throw new IllegalStateException("Uploaded audio is empty or too short");
                }
                // Cap uploaded audio to 20s window if longer, matching 20s recording workflow
                int maxSamples = (int) (TARGET_DURATION_SEC * AudioDSP.SR);
                if (wav.length > maxSamples) {
                    float[] trimmed = new float[maxSamples];
                    System.arraycopy(wav, 0, trimmed, 0, maxSamples);
                    wav = trimmed;
                }
                final float[] loaded = wav;
                if (!isAdded()) return;
                requireActivity().runOnUiThread(() -> {
                    lastSourceType = "Uploaded Audio";
                    onRawAudioCaptured(loaded);
                    Toast.makeText(requireContext(), "Audio loaded. Tap Remove Noise to clean it.", Toast.LENGTH_SHORT).show();
                });
            } catch (Exception e) {
                if (isAdded()) {
                    requireActivity().runOnUiThread(() ->
                            Toast.makeText(requireContext(), "Upload failed: " + e.getMessage(), Toast.LENGTH_LONG).show());
                }
            }
        }, "upload-audio").start();
    }

    private void showEspConfigDialog() {
        View dlgView = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_esp_config, null);
        EditText etIp = dlgView.findViewById(R.id.etEspIp);
        EditText etPort = dlgView.findViewById(R.id.etEspPort);
        EditText etSsid = dlgView.findViewById(R.id.etEspSsid);
        EditText etPass = dlgView.findViewById(R.id.etEspPassword);
        Spinner spProto = dlgView.findViewById(R.id.spProtocol);
        Spinner spFmt = dlgView.findViewById(R.id.spSampleFormat);

        Esp32Config cfg = repo.getEsp32Config();
        etIp.setText(cfg.hostIp);
        etPort.setText(String.valueOf(cfg.port));
        etSsid.setText(cfg.apSsid);
        etPass.setText(cfg.apPassword);

        String[] protos = {"Auto Detect (WS / HTTP / TCP)", "WebSocket (/ws)", "HTTP Stream (/start, /stream)", "Raw TCP Socket"};
        spProto.setAdapter(new ArrayAdapter<>(requireContext(), android.R.layout.simple_spinner_dropdown_item, protos));
        spProto.setSelection(Math.min(cfg.protocol, protos.length - 1));

        String[] fmts = {"Auto (16-bit PCM)", "16-bit Signed PCM (16 kHz)", "8-bit Analog ADC Unsigned (16 kHz)"};
        spFmt.setAdapter(new ArrayAdapter<>(requireContext(), android.R.layout.simple_spinner_dropdown_item, fmts));
        spFmt.setSelection(Math.min(cfg.sampleFormat, fmts.length - 1));

        dlgView.findViewById(R.id.btnOpenWifiPanel).setOnClickListener(v -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startActivity(new Intent(Settings.Panel.ACTION_WIFI));
            } else {
                startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS));
            }
        });

        new AlertDialog.Builder(requireContext())
                .setView(dlgView)
                .setPositiveButton("Save", (d, w) -> {
                    cfg.hostIp = etIp.getText().toString().trim();
                    try {
                        cfg.port = Integer.parseInt(etPort.getText().toString().trim());
                    } catch (NumberFormatException e) {
                        cfg.port = 81;
                    }
                    cfg.apSsid = etSsid.getText().toString().trim();
                    cfg.apPassword = etPass.getText().toString();
                    cfg.protocol = spProto.getSelectedItemPosition();
                    cfg.sampleFormat = spFmt.getSelectedItemPosition();
                    repo.saveEsp32Config(cfg);
                    refreshEspHeader();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        AudioPlayerManager.getInstance().stop();
    }
}
