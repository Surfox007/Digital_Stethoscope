package com.spondon.lungdenoiser.ui;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.spondon.lungdenoiser.R;
import com.spondon.lungdenoiser.audio.AudioPlayerManager;
import com.spondon.lungdenoiser.data.AppRepository;
import com.spondon.lungdenoiser.model.PatientRecord;
import com.spondon.lungdenoiser.model.RecordingItem;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class LibraryAdapter extends RecyclerView.Adapter<LibraryAdapter.Holder> {

    public interface Listener {
        void onPlayToggle(RecordingItem item);
        void onViewReport(RecordingItem item);
        void onDownload(RecordingItem item);
        void onRename(RecordingItem item);
        void onAddToPatient(RecordingItem item);
        void onDelete(RecordingItem item);
    }

    private final List<RecordingItem> items = new ArrayList<>();
    private final AppRepository repo;
    private final Listener listener;
    private final SimpleDateFormat fmt = new SimpleDateFormat("MMM dd, yyyy HH:mm", Locale.US);

    public LibraryAdapter(AppRepository repo, Listener listener) {
        this.repo = repo;
        this.listener = listener;
    }

    public void setItems(List<RecordingItem> newItems) {
        items.clear();
        items.addAll(newItems);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_recording, parent, false);
        return new Holder(v);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int position) {
        RecordingItem r = items.get(position);
        h.tvTitle.setText(r.title);
        int sec = (int) Math.round(r.durationSec);
        String meta = fmt.format(new Date(r.timestampMs)) + String.format(Locale.US, " · %02d:%02d", sec / 60, sec % 60);
        h.tvMeta.setText(meta);

        android.content.Context ctx = h.itemView.getContext();
        if (r.isDenoised) {
            h.tvBadge.setBackgroundResource(R.drawable.bg_pill_primary);
            h.tvBadge.setTextColor(ContextCompat.getColor(ctx, R.color.brand_primary_dark));
            h.tvBadge.setText(String.format(Locale.US, "CLEANED · −%.1f dB", Math.max(0f, r.noiseReductionDb)));
        } else {
            h.tvBadge.setBackgroundResource(R.drawable.bg_pill_neutral);
            h.tvBadge.setTextColor(ContextCompat.getColor(ctx, R.color.text_secondary));
            h.tvBadge.setText("RAW");
        }

        PatientRecord pat = repo.findPatient(r.patientId);
        if (pat != null) {
            h.tvPatientBadge.setVisibility(View.VISIBLE);
            h.tvPatientBadge.setText(pat.name);
        } else {
            h.tvPatientBadge.setVisibility(View.GONE);
        }

        boolean playing = AudioPlayerManager.getInstance().isPlayingTag("lib_" + r.id);
        h.btnPlay.setImageResource(playing ? R.drawable.ic_pause : R.drawable.ic_play);

        h.btnPlay.setOnClickListener(v -> listener.onPlayToggle(r));
        h.btnViewReport.setOnClickListener(v -> listener.onViewReport(r));
        h.btnDownload.setOnClickListener(v -> listener.onDownload(r));
        h.btnRename.setOnClickListener(v -> listener.onRename(r));
        h.btnAddToPatient.setOnClickListener(v -> listener.onAddToPatient(r));
        h.btnDelete.setOnClickListener(v -> listener.onDelete(r));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class Holder extends RecyclerView.ViewHolder {
        final TextView tvTitle, tvMeta, tvBadge, tvPatientBadge, btnViewReport;
        final ImageButton btnPlay, btnDownload, btnRename, btnAddToPatient, btnDelete;

        Holder(@NonNull View v) {
            super(v);
            tvTitle = v.findViewById(R.id.tvRecTitle);
            tvMeta = v.findViewById(R.id.tvRecMeta);
            tvBadge = v.findViewById(R.id.tvRecBadge);
            tvPatientBadge = v.findViewById(R.id.tvPatientBadge);
            btnViewReport = v.findViewById(R.id.btnViewReport);
            btnPlay = v.findViewById(R.id.btnPlayItem);
            btnDownload = v.findViewById(R.id.btnDownloadItem);
            btnRename = v.findViewById(R.id.btnRenameItem);
            btnAddToPatient = v.findViewById(R.id.btnAddToPatient);
            btnDelete = v.findViewById(R.id.btnDeleteItem);
        }
    }
}
