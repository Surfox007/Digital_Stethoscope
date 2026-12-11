package com.spondon.lungdenoiser.ui;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.spondon.lungdenoiser.R;
import com.spondon.lungdenoiser.audio.AudioPlayerManager;
import com.spondon.lungdenoiser.data.AppRepository;
import com.spondon.lungdenoiser.model.PatientRecord;
import com.spondon.lungdenoiser.model.RecordingItem;

import java.io.File;
import java.util.List;
import java.util.Locale;

public final class PatientDetailDialog {

    private PatientDetailDialog() {}

    public static void show(Context ctx, AppRepository repo, PatientRecord patient, Runnable onChanged) {
        View v = LayoutInflater.from(ctx).inflate(R.layout.dialog_patient_detail, null);
        AlertDialog dialog = new AlertDialog.Builder(ctx).setView(v).create();

        ((TextView) v.findViewById(R.id.tvDetailPatientName)).setText(patient.name);
        String sex = (patient.sex == null || patient.sex.trim().isEmpty()) ? "Unspecified" : patient.sex.trim();
        ((TextView) v.findViewById(R.id.tvDetailPatientInfo)).setText(
                String.format(Locale.US, "Age %d · %s", patient.age, sex));
        TextView tvNotes = v.findViewById(R.id.tvDetailPatientNotes);
        tvNotes.setText(patient.notes != null && !patient.notes.trim().isEmpty()
                ? patient.notes.trim() : "No clinical notes.");

        RecyclerView rv = v.findViewById(R.id.rvPatientRecordings);
        TextView tvEmpty = v.findViewById(R.id.tvNoPatientRecs);
        rv.setLayoutManager(new LinearLayoutManager(ctx));

        List<RecordingItem> recs = repo.getRecordingsForPatient(patient.id);
        tvEmpty.setVisibility(recs.isEmpty() ? View.VISIBLE : View.GONE);

        final RecyclerView.Adapter<?>[] adapterHolder = new RecyclerView.Adapter<?>[1];
        adapterHolder[0] = new RecyclerView.Adapter<RecHolder>() {
            @NonNull
            @Override
            public RecHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
                View row = LayoutInflater.from(parent.getContext())
                        .inflate(R.layout.item_patient_recording, parent, false);
                return new RecHolder(row);
            }

            @Override
            public void onBindViewHolder(@NonNull RecHolder h, int position) {
                RecordingItem r = recs.get(position);
                h.tvTitle.setText(r.title);
                h.tvMeta.setText(r.isDenoised
                        ? String.format(Locale.US, "Cleaned · −%.1f dB", Math.max(0f, r.noiseReductionDb))
                        : "Raw recording");
                h.tvMeta.setTextColor(ContextCompat.getColor(ctx, r.isDenoised ? R.color.brand_primary_dark : R.color.text_secondary));
                boolean playing = AudioPlayerManager.getInstance().isPlayingTag("pat_" + r.id);
                h.btnPlay.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);

                h.btnPlay.setOnClickListener(view1 -> {
                    File f = r.isDenoised && r.pureFileName != null
                            ? repo.getAudioFile(r.pureFileName)
                            : repo.getAudioFile(r.rawFileName);
                    try {
                        AudioPlayerManager.getInstance().togglePlay(f, "pat_" + r.id,
                                () -> h.itemView.post(() -> adapterHolder[0].notifyDataSetChanged()));
                        adapterHolder[0].notifyDataSetChanged();
                    } catch (Exception e) {
                        Toast.makeText(ctx, e.getMessage(), Toast.LENGTH_SHORT).show();
                    }
                });

                h.btnDetach.setOnClickListener(view1 -> {
                    repo.assignRecordingToPatient(r.id, null);
                    recs.remove(position);
                    adapterHolder[0].notifyDataSetChanged();
                    tvEmpty.setVisibility(recs.isEmpty() ? View.VISIBLE : View.GONE);
                    if (onChanged != null) onChanged.run();
                });

                h.itemView.setOnClickListener(view1 ->
                        RecordingReportDialog.show(ctx, repo, r, onChanged));
            }

            @Override
            public int getItemCount() {
                return recs.size();
            }
        };
        rv.setAdapter(adapterHolder[0]);

        v.findViewById(R.id.btnDeletePatient).setOnClickListener(view1 ->
                new AlertDialog.Builder(ctx)
                        .setTitle("Delete patient")
                        .setMessage("Remove " + patient.name + " from patient records? Library recordings will be kept.")
                        .setPositiveButton("Delete", (d, w) -> {
                            repo.deletePatient(patient.id);
                            dialog.dismiss();
                            if (onChanged != null) onChanged.run();
                        })
                        .setNegativeButton("Cancel", null)
                        .show());

        v.findViewById(R.id.btnClosePatientDetail).setOnClickListener(view1 -> dialog.dismiss());
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    static class RecHolder extends RecyclerView.ViewHolder {
        final TextView tvTitle, tvMeta;
        final ImageButton btnPlay, btnDetach;

        RecHolder(@NonNull View v) {
            super(v);
            tvTitle = v.findViewById(R.id.tvPRecTitle);
            tvMeta = v.findViewById(R.id.tvPRecMeta);
            btnPlay = v.findViewById(R.id.btnPRecPlay);
            btnDetach = v.findViewById(R.id.btnPRecDetach);
        }
    }
}
