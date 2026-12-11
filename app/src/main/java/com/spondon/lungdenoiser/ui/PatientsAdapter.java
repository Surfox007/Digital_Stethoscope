package com.spondon.lungdenoiser.ui;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.spondon.lungdenoiser.R;
import com.spondon.lungdenoiser.data.AppRepository;
import com.spondon.lungdenoiser.model.PatientRecord;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class PatientsAdapter extends RecyclerView.Adapter<PatientsAdapter.Holder> {

    public interface OnPatientClickListener {
        void onClick(PatientRecord patient);
    }

    private final List<PatientRecord> list = new ArrayList<>();
    private final AppRepository repo;
    private final OnPatientClickListener listener;

    public PatientsAdapter(AppRepository repo, OnPatientClickListener listener) {
        this.repo = repo;
        this.listener = listener;
    }

    public void setPatients(List<PatientRecord> patients) {
        list.clear();
        list.addAll(patients);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_patient, parent, false);
        return new Holder(v);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int position) {
        PatientRecord p = list.get(position);
        h.tvInitials.setText(p.getInitials());
        h.tvName.setText(p.name);
        int count = repo.getRecordingsForPatient(p.id).size();
        String sex = (p.sex == null || p.sex.trim().isEmpty()) ? "Unspecified" : p.sex.trim();
        h.tvDemo.setText(String.format(Locale.US, "Age %d · %s · %d %s",
                p.age, sex, count, count == 1 ? "recording" : "recordings"));
        if (p.notes != null && !p.notes.trim().isEmpty()) {
            h.tvNotes.setVisibility(View.VISIBLE);
            h.tvNotes.setText(p.notes.trim());
        } else {
            h.tvNotes.setVisibility(View.GONE);
        }
        h.itemView.setOnClickListener(v -> listener.onClick(p));
    }

    @Override
    public int getItemCount() {
        return list.size();
    }

    static class Holder extends RecyclerView.ViewHolder {
        final TextView tvInitials, tvName, tvDemo, tvNotes;

        Holder(@NonNull View v) {
            super(v);
            tvInitials = v.findViewById(R.id.tvPatientInitials);
            tvName = v.findViewById(R.id.tvPatientName);
            tvDemo = v.findViewById(R.id.tvPatientDemographics);
            tvNotes = v.findViewById(R.id.tvPatientNotes);
        }
    }
}
