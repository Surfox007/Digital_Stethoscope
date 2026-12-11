package com.spondon.lungdenoiser.ui;

import android.content.Context;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.spondon.lungdenoiser.MainActivity;
import com.spondon.lungdenoiser.R;
import com.spondon.lungdenoiser.data.AppRepository;
import com.spondon.lungdenoiser.model.PatientRecord;

import java.util.List;
import java.util.UUID;

public class PatientsFragment extends Fragment {

    public interface OnPatientCreated {
        void onCreated(PatientRecord patient);
    }

    private AppRepository repo;
    private PatientsAdapter adapter;
    private TextView tvEmpty;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_patients, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        repo = AppRepository.getInstance(requireContext());
        tvEmpty = view.findViewById(R.id.tvEmptyPatients);
        RecyclerView rv = view.findViewById(R.id.rvPatients);
        rv.setLayoutManager(new LinearLayoutManager(requireContext()));

        adapter = new PatientsAdapter(repo, patient -> PatientDetailDialog.show(requireContext(), repo, patient, () -> {
            refreshList();
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).notifyLibraryUpdated();
            }
        }));
        rv.setAdapter(adapter);

        view.findViewById(R.id.btnAddPatient).setOnClickListener(v ->
                showAddPatientDialog(requireContext(), repo, p -> refreshList()));

        refreshList();
    }

    public void refreshList() {
        if (repo == null || adapter == null) return;
        List<PatientRecord> list = repo.getAllPatients();
        adapter.setPatients(list);
        tvEmpty.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
    }

    public static void showAddPatientDialog(Context ctx, AppRepository repo, OnPatientCreated cb) {
        View dlgView = LayoutInflater.from(ctx).inflate(R.layout.dialog_add_patient, null);
        EditText etName = dlgView.findViewById(R.id.etPatientName);
        EditText etAge = dlgView.findViewById(R.id.etPatientAge);
        EditText etSex = dlgView.findViewById(R.id.etPatientSex);
        EditText etNotes = dlgView.findViewById(R.id.etPatientNotes);

        new AlertDialog.Builder(ctx)
                .setTitle("Add Patient Record")
                .setView(dlgView)
                .setPositiveButton("Save", (d, w) -> {
                    String name = etName.getText().toString().trim();
                    if (name.isEmpty()) {
                        Toast.makeText(ctx, "Patient name is required", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    int age = 0;
                    try {
                        age = Integer.parseInt(etAge.getText().toString().trim());
                    } catch (NumberFormatException ignored) {}

                    PatientRecord p = new PatientRecord();
                    p.id = UUID.randomUUID().toString();
                    p.name = name;
                    p.age = age;
                    p.sex = etSex.getText().toString().trim();
                    p.notes = etNotes.getText().toString().trim();
                    p.createdAtMs = System.currentTimeMillis();
                    repo.addPatient(p);
                    if (cb != null) cb.onCreated(p);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }
}
