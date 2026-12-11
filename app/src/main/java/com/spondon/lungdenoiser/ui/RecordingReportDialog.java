package com.spondon.lungdenoiser.ui;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;
import com.spondon.lungdenoiser.R;
import com.spondon.lungdenoiser.audio.AudioDSP;
import com.spondon.lungdenoiser.audio.AudioPlayerManager;
import com.spondon.lungdenoiser.audio.LungDenoiserEngine;
import com.spondon.lungdenoiser.audio.WavIO;
import com.spondon.lungdenoiser.data.AppRepository;
import com.spondon.lungdenoiser.model.DenoiseResult;
import com.spondon.lungdenoiser.model.RecordingItem;

import java.io.File;
import java.util.Locale;

public final class RecordingReportDialog {

    private static final int ENVELOPE_POINTS = 240;

    private RecordingReportDialog() {}

    public static void show(Context ctx, AppRepository repo, RecordingItem item, Runnable onUpdated) {
        View v = LayoutInflater.from(ctx).inflate(R.layout.dialog_recording_report, null);
        AlertDialog dialog = new AlertDialog.Builder(ctx).setView(v).create();

        TextView tvTitle = v.findViewById(R.id.tvReportTitle);
        TextView tvMeta = v.findViewById(R.id.tvReportMeta);
        TextView tvSnrBadge = v.findViewById(R.id.tvReportSnrBadge);

        TextView tabPure = v.findViewById(R.id.tabSpecPure);
        TextView tabRaw = v.findViewById(R.id.tabSpecRaw);
        SpectrogramView specView = v.findViewById(R.id.spectrogramView);

        TextView tvBreathRate = v.findViewById(R.id.tvReportBreathRate);
        TextView tabPpgPure = v.findViewById(R.id.tabReportPpgPure);
        TextView tabPpgRaw = v.findViewById(R.id.tabReportPpgRaw);
        TextView tabPpgCompare = v.findViewById(R.id.tabReportPpgCompare);
        BreathEnvelopeView ppgView = v.findViewById(R.id.reportPpgView);

        TextView tvRed = v.findViewById(R.id.tvReportNoiseReduction);

        MaterialButton btnPlayRaw = v.findViewById(R.id.btnReportPlayRaw);
        MaterialButton btnPlayPure = v.findViewById(R.id.btnReportPlayPure);
        MaterialButton btnDenoiseNow = v.findViewById(R.id.btnReportDenoiseNow);
        MaterialButton btnClose = v.findViewById(R.id.btnReportClose);

        tvTitle.setText(item.title);
        int sec = (int) Math.round(item.durationSec);
        tvMeta.setText(String.format(Locale.US, "%s · %s · %02d:%02d",
                item.placement, item.sourceType != null ? item.sourceType : "Audio", sec / 60, sec % 60));

        final float[][] rawSamplesHolder = new float[1][];
        final float[][] pureSamplesHolder = new float[1][];
        final float[][] rawEnvHolder = new float[1][];
        final float[][] pureEnvHolder = new float[1][];

        Runnable bindMetrics = () -> {
            if (item.isDenoised) {
                tvSnrBadge.setText("CLEANED");
                tvSnrBadge.setBackgroundResource(R.drawable.bg_pill_primary);
                tvSnrBadge.setTextColor(ContextCompat.getColor(ctx, R.color.brand_primary_dark));
                tvRed.setText(String.format(Locale.US,
                        "Noise removed · quiet parts −%.1f dB quieter.",
                        Math.max(0f, item.noiseReductionDb)));
                btnPlayPure.setVisibility(View.VISIBLE);
                tabPure.setVisibility(View.VISIBLE);
                tabPpgPure.setVisibility(View.VISIBLE);
                tabPpgCompare.setVisibility(View.VISIBLE);
                btnDenoiseNow.setVisibility(View.GONE);
            } else {
                tvSnrBadge.setText("RAW");
                tvSnrBadge.setBackgroundResource(R.drawable.bg_pill_neutral);
                tvSnrBadge.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
                tvRed.setText("Raw recording. Tap Remove Noise to clean it.");
                btnPlayPure.setVisibility(View.GONE);
                tabPure.setVisibility(View.GONE);
                tabPpgPure.setVisibility(View.GONE);
                tabPpgCompare.setVisibility(View.GONE);
                btnDenoiseNow.setVisibility(View.VISIBLE);
            }
        };
        bindMetrics.run();

        Runnable selectSpecPure = () -> {
            styleChip(ctx, tabPure, true);
            styleChip(ctx, tabRaw, false);
            if (pureSamplesHolder[0] != null) {
                specView.setAudioSamples(pureSamplesHolder[0]);
            } else {
                loadSpecAsync(repo.getAudioFile(item.pureFileName), specView);
            }
        };

        Runnable selectSpecRaw = () -> {
            styleChip(ctx, tabRaw, true);
            styleChip(ctx, tabPure, false);
            if (rawSamplesHolder[0] != null) {
                specView.setAudioSamples(rawSamplesHolder[0]);
            } else {
                loadSpecAsync(repo.getAudioFile(item.rawFileName), specView);
            }
        };

        java.util.function.IntConsumer selectPpgMode = mode -> {
            styleChip(ctx, tabPpgPure, mode == BreathEnvelopeView.MODE_PURE);
            styleChip(ctx, tabPpgRaw, mode == BreathEnvelopeView.MODE_RAW);
            styleChip(ctx, tabPpgCompare, mode == BreathEnvelopeView.MODE_COMPARE);
            ppgView.setGraphMode(mode);
            float[] rateSrc = (mode == BreathEnvelopeView.MODE_RAW || pureSamplesHolder[0] == null)
                    ? rawSamplesHolder[0] : pureSamplesHolder[0];
            int rpm = rateSrc != null ? AudioDSP.measureBreathRateRpm(rateSrc) : -1;
            tvBreathRate.setText(rpm > 0
                    ? String.format(Locale.US, "Breathing rate ≈ %d /min", rpm)
                    : ctx.getString(R.string.breath_rate_unknown));
        };

        Runnable loadAllVisuals = () -> new Thread(() -> {
            try {
                File rawFile = repo.getAudioFile(item.rawFileName);
                if (rawFile != null && rawFile.exists()) {
                    float[] raw = WavIO.readWavAs16kMono(rawFile);
                    rawSamplesHolder[0] = raw;
                    rawEnvHolder[0] = AudioDSP.computeBreathEnvelope(raw, ENVELOPE_POINTS);
                }
                if (item.isDenoised && item.pureFileName != null) {
                    File pureFile = repo.getAudioFile(item.pureFileName);
                    if (pureFile != null && pureFile.exists()) {
                        float[] pure = WavIO.readWavAs16kMono(pureFile);
                        pureSamplesHolder[0] = pure;
                        pureEnvHolder[0] = AudioDSP.computeBreathEnvelope(pure, ENVELOPE_POINTS);
                    }
                }
                specView.post(() -> {
                    double dur = item.durationSec > 0 ? item.durationSec
                            : (rawSamplesHolder[0] != null ? rawSamplesHolder[0].length / (double) AudioDSP.SR : 20.0);
                    ppgView.setEnvelopes(rawEnvHolder[0], pureEnvHolder[0], dur);
                    if (item.isDenoised && pureSamplesHolder[0] != null) {
                        selectSpecPure.run();
                        selectPpgMode.accept(BreathEnvelopeView.MODE_PURE);
                    } else {
                        selectSpecRaw.run();
                        selectPpgMode.accept(BreathEnvelopeView.MODE_RAW);
                    }
                });
            } catch (Exception ignored) {}
        }, "report-visuals").start();

        loadAllVisuals.run();

        tabPure.setOnClickListener(view1 -> selectSpecPure.run());
        tabRaw.setOnClickListener(view1 -> selectSpecRaw.run());

        tabPpgPure.setOnClickListener(view1 -> selectPpgMode.accept(BreathEnvelopeView.MODE_PURE));
        tabPpgRaw.setOnClickListener(view1 -> selectPpgMode.accept(BreathEnvelopeView.MODE_RAW));
        tabPpgCompare.setOnClickListener(view1 -> selectPpgMode.accept(BreathEnvelopeView.MODE_COMPARE));

        final String rawTag = "rep_raw_" + item.id;
        final String pureTag = "rep_pure_" + item.id;

        // Moves the vertical playhead line across the breathing graph while playing in the report
        AudioPlayerManager.OnPlaybackProgressListener progressListener = new AudioPlayerManager.OnPlaybackProgressListener() {
            @Override
            public void onProgress(int positionMs, int durationMs) {
                float p = durationMs > 0 ? Math.max(0f, Math.min(1f, positionMs / (float) durationMs)) : 0f;
                ppgView.post(() -> ppgView.setPlayheadProgress(p));
            }

            @Override
            public void onStateChanged(boolean isPlaying, boolean isPaused) {
                ppgView.post(() -> {
                    AudioPlayerManager pm = AudioPlayerManager.getInstance();
                    btnPlayRaw.setText(pm.isPlayingTag(rawTag) ? "Stop raw" : "Play raw");
                    btnPlayPure.setText(pm.isPlayingTag(pureTag) ? "Stop cleaned" : "Play cleaned");
                });
            }

            @Override
            public void onCompleted() {
                ppgView.post(() -> {
                    ppgView.setPlayheadProgress(0f);
                    btnPlayRaw.setText("Play raw");
                    btnPlayPure.setText("Play cleaned");
                });
            }
        };

        ppgView.setOnSeekListener((progress, finished) -> {
            AudioPlayerManager pm = AudioPlayerManager.getInstance();
            if (pm.isPlayingTag(rawTag) || pm.isPlayingTag(pureTag)) {
                int durMs = pm.getDurationMs();
                if (durMs > 0) {
                    int targetMs = Math.round(progress * durMs);
                    if (finished) pm.seekTo(targetMs);
                }
            }
        });

        btnPlayRaw.setOnClickListener(view1 -> {
            AudioPlayerManager pm = AudioPlayerManager.getInstance();
            if (pm.isPlayingTag(rawTag)) {
                pm.stop();
                ppgView.setPlayheadProgress(0f);
                btnPlayRaw.setText("Play raw");
                return;
            }
            File f = repo.getAudioFile(item.rawFileName);
            try {
                pm.playFrom(f, rawTag, 0, () -> ppgView.post(() -> {
                    btnPlayRaw.setText("Play raw");
                    if (!pm.isPlayingTag(pureTag)) ppgView.setPlayheadProgress(0f);
                }), progressListener);
            } catch (Exception e) {
                Toast.makeText(ctx, e.getMessage(), Toast.LENGTH_SHORT).show();
            }
        });

        btnPlayPure.setOnClickListener(view1 -> {
            AudioPlayerManager pm = AudioPlayerManager.getInstance();
            if (pm.isPlayingTag(pureTag)) {
                pm.stop();
                ppgView.setPlayheadProgress(0f);
                btnPlayPure.setText("Play cleaned");
                return;
            }
            File f = repo.getAudioFile(item.pureFileName);
            try {
                pm.playFrom(f, pureTag, 0, () -> ppgView.post(() -> {
                    btnPlayPure.setText("Play cleaned");
                    if (!pm.isPlayingTag(rawTag)) ppgView.setPlayheadProgress(0f);
                }), progressListener);
            } catch (Exception e) {
                Toast.makeText(ctx, e.getMessage(), Toast.LENGTH_SHORT).show();
            }
        });

        dialog.setOnDismissListener(d -> {
            AudioPlayerManager pm = AudioPlayerManager.getInstance();
            if (pm.isPlayingTag(rawTag) || pm.isPlayingTag(pureTag)) {
                pm.stop();
            }
        });

        btnDenoiseNow.setOnClickListener(view1 -> {
            btnDenoiseNow.setEnabled(false);
            btnDenoiseNow.setText("Cleaning…");
            new Thread(() -> {
                try {
                    float[] raw = WavIO.readWavAs16kMono(repo.getAudioFile(item.rawFileName));
                    DenoiseResult dr = LungDenoiserEngine.getInstance(ctx).denoise(raw, null);
                    String pureName = repo.createAudioFileName("pure");
                    float[] pureScaled = normalizeForSave(dr.pureLung);
                    WavIO.writeWav16kMono(repo.getAudioFile(pureName), pureScaled);

                    item.pureFileName = pureName;
                    item.isDenoised = true;
                    item.noiseReductionDb = dr.noiseAttenuationDb;
                    repo.addOrUpdateRecording(item);

                    tvTitle.post(() -> {
                        bindMetrics.run();
                        loadAllVisuals.run();
                        if (onUpdated != null) onUpdated.run();
                        Toast.makeText(ctx, "Clean lung sound saved", Toast.LENGTH_SHORT).show();
                    });
                } catch (Exception e) {
                    tvTitle.post(() -> {
                        btnDenoiseNow.setEnabled(true);
                        btnDenoiseNow.setText(R.string.btn_remove_noise);
                        Toast.makeText(ctx, "Error: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    });
                }
            }).start();
        });

        btnClose.setOnClickListener(view1 -> dialog.dismiss());
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    private static void styleChip(Context ctx, TextView chip, boolean selected) {
        chip.setBackgroundResource(selected ? R.drawable.bg_chip_selected : R.drawable.bg_chip_unselected);
        chip.setTextColor(ContextCompat.getColor(ctx, selected ? R.color.white : R.color.text_primary));
    }

    private static float[] normalizeForSave(float[] samples) {
        float peak = 0f;
        for (float v : samples) peak = Math.max(peak, Math.abs(v));
        if (peak < 0.005f || peak > 0.75f) return samples;
        float g = Math.min(6.0f, 0.75f / peak);
        float[] out = new float[samples.length];
        for (int i = 0; i < samples.length; i++) out[i] = Math.max(-1f, Math.min(1f, samples[i] * g));
        return out;
    }

    private static void loadSpecAsync(File f, SpectrogramView view) {
        if (f == null || !f.exists()) return;
        new Thread(() -> {
            try {
                float[] wav = WavIO.readWavAs16kMono(f);
                view.post(() -> view.setAudioSamples(wav));
            } catch (Exception ignored) {}
        }).start();
    }
}
