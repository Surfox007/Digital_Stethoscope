package com.spondon.lungdenoiser.ui;

import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.spondon.lungdenoiser.MainActivity;
import com.spondon.lungdenoiser.R;
import com.spondon.lungdenoiser.audio.AudioDSP;
import com.spondon.lungdenoiser.audio.AudioExportHelper;
import com.spondon.lungdenoiser.audio.AudioPlayerManager;
import com.spondon.lungdenoiser.audio.WavIO;
import com.spondon.lungdenoiser.data.AppRepository;
import com.spondon.lungdenoiser.model.PatientRecord;
import com.spondon.lungdenoiser.model.RecordingItem;

import java.io.File;
import java.io.InputStream;
import java.util.List;
import java.util.UUID;

public class LibraryFragment extends Fragment {

    private AppRepository repo;
    private LibraryAdapter adapter;
    private TextView tvEmpty;

    private final ActivityResultLauncher<String[]> importPickerLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null) importWavFromUri(uri);
            });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_library, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        repo = AppRepository.getInstance(requireContext());
        tvEmpty = view.findViewById(R.id.tvEmptyLibrary);
        RecyclerView rv = view.findViewById(R.id.rvLibrary);
        rv.setLayoutManager(new LinearLayoutManager(requireContext()));

        adapter = new LibraryAdapter(repo, new LibraryAdapter.Listener() {
            @Override
            public void onPlayToggle(RecordingItem item) {
                File f = item.isDenoised && item.pureFileName != null
                        ? repo.getAudioFile(item.pureFileName)
                        : repo.getAudioFile(item.rawFileName);
                try {
                    AudioPlayerManager.getInstance().togglePlay(f, "lib_" + item.id, () -> {
                        if (isAdded()) requireActivity().runOnUiThread(() -> adapter.notifyDataSetChanged());
                    });
                    adapter.notifyDataSetChanged();
                } catch (Exception e) {
                    Toast.makeText(requireContext(), "Playback error: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void onViewReport(RecordingItem item) {
                RecordingReportDialog.show(requireContext(), repo, item, () -> {
                    refreshList();
                    if (getActivity() instanceof MainActivity) {
                        ((MainActivity) getActivity()).notifyLibraryUpdated();
                    }
                });
            }

            @Override
            public void onDownload(RecordingItem item) {
                if (item.isDenoised && item.pureFileName != null) {
                    String[] choices = new String[]{"Cleaned audio (WAV)", "Raw audio (WAV)"};
                    new AlertDialog.Builder(requireContext())
                            .setTitle("Download \"" + item.title + "\"")
                            .setItems(choices, (d, which) -> {
                                File src = which == 0
                                        ? repo.getAudioFile(item.pureFileName)
                                        : repo.getAudioFile(item.rawFileName);
                                String suffix = which == 0 ? "cleaned" : "raw";
                                exportRecording(src, item.title, suffix);
                            })
                            .setNegativeButton("Cancel", null)
                            .show();
                } else {
                    exportRecording(repo.getAudioFile(item.rawFileName), item.title, "raw");
                }
            }

            @Override
            public void onRename(RecordingItem item) {
                showRenameDialog(item);
            }

            @Override
            public void onAddToPatient(RecordingItem item) {
                showAssignPatientDialog(item);
            }

            @Override
            public void onDelete(RecordingItem item) {
                new AlertDialog.Builder(requireContext())
                        .setTitle("Delete recording")
                        .setMessage("Delete \"" + item.title + "\" from library?")
                        .setPositiveButton("Delete", (d, w) -> {
                            AudioPlayerManager.getInstance().stop();
                            repo.deleteRecording(item.id);
                            refreshList();
                            if (getActivity() instanceof MainActivity) {
                                ((MainActivity) getActivity()).notifyLibraryUpdated();
                            }
                        })
                        .setNegativeButton("Cancel", null)
                        .show();
            }
        });
        rv.setAdapter(adapter);

        view.findViewById(R.id.btnImportAudio).setOnClickListener(v ->
                importPickerLauncher.launch(new String[]{"audio/*", "application/octet-stream"}));

        refreshList();
    }

    public void refreshList() {
        if (repo == null || adapter == null) return;
        List<RecordingItem> list = repo.getAllRecordings();
        adapter.setItems(list);
        tvEmpty.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
    }

    // Exports the selected raw or cleaned WAV file into the phone's Downloads/DigitalStethoscope folder
    private void exportRecording(File src, String title, String suffix) {
        try {
            String savedPath = AudioExportHelper.saveWavToDownloads(requireContext(), src, title, suffix);
            Toast.makeText(requireContext(), "Saved to " + savedPath, Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(requireContext(), "Download failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void showRenameDialog(RecordingItem item) {
        EditText et = new EditText(requireContext());
        et.setText(item.title);
        et.setSelection(item.title.length());
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        et.setPadding(pad, pad / 2, pad, pad / 2);

        new AlertDialog.Builder(requireContext())
                .setTitle("Rename recording")
                .setView(et)
                .setPositiveButton("Save", (d, w) -> {
                    String name = et.getText().toString().trim();
                    if (!name.isEmpty()) {
                        repo.renameRecording(item.id, name);
                        refreshList();
                        if (getActivity() instanceof MainActivity) {
                            ((MainActivity) getActivity()).notifyLibraryUpdated();
                        }
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showAssignPatientDialog(RecordingItem item) {
        List<PatientRecord> patients = repo.getAllPatients();
        if (patients.isEmpty()) {
            new AlertDialog.Builder(requireContext())
                    .setTitle("No patients yet")
                    .setMessage("Create a patient record first so you can attach this lung recording.")
                    .setPositiveButton("Create patient", (d, w) -> showQuickCreatePatientAndAttach(item))
                    .setNegativeButton("Cancel", null)
                    .show();
            return;
        }

        String[] names = new String[patients.size() + 1];
        for (int i = 0; i < patients.size(); i++) {
            names[i] = patients.get(i).name + " (Age " + patients.get(i).age + ")";
        }
        names[patients.size()] = "Create new patient";

        new AlertDialog.Builder(requireContext())
                .setTitle("Add to patient")
                .setItems(names, (d, idx) -> {
                    if (idx == patients.size()) {
                        showQuickCreatePatientAndAttach(item);
                    } else {
                        PatientRecord chosen = patients.get(idx);
                        repo.assignRecordingToPatient(item.id, chosen.id);
                        refreshList();
                        if (getActivity() instanceof MainActivity) {
                            ((MainActivity) getActivity()).notifyLibraryUpdated();
                        }
                        Toast.makeText(requireContext(), "Added to " + chosen.name, Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showQuickCreatePatientAndAttach(RecordingItem item) {
        PatientsFragment.showAddPatientDialog(requireContext(), repo, newPatient -> {
            repo.assignRecordingToPatient(item.id, newPatient.id);
            refreshList();
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).notifyLibraryUpdated();
            }
            Toast.makeText(requireContext(), "Added to " + newPatient.name, Toast.LENGTH_SHORT).show();
        });
    }

    private void importWavFromUri(Uri uri) {
        Toast.makeText(requireContext(), "Importing audio…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            try (InputStream is = requireContext().getContentResolver().openInputStream(uri)) {
                float[] wav = WavIO.readWavStreamAs16kMono(is);
                float[] proc = AudioDSP.preprocessWave(wav);
                String rawName = repo.createAudioFileName("imp");
                WavIO.writeWav16kMono(repo.getAudioFile(rawName), proc);

                RecordingItem item = new RecordingItem();
                item.id = UUID.randomUUID().toString();
                item.title = queryDisplayName(uri);
                item.placement = "Imported";
                item.timestampMs = System.currentTimeMillis();
                item.durationSec = proc.length / (double) AudioDSP.SR;
                item.rawFileName = rawName;
                item.isDenoised = false;
                item.sourceType = "Imported WAV";
                repo.addOrUpdateRecording(item);

                if (!isAdded()) return;
                requireActivity().runOnUiThread(() -> {
                    refreshList();
                    Toast.makeText(requireContext(), "Imported. Open the report to remove noise.", Toast.LENGTH_SHORT).show();
                });
            } catch (Exception e) {
                if (isAdded()) {
                    requireActivity().runOnUiThread(() ->
                            Toast.makeText(requireContext(), "Import failed (need WAV): " + e.getMessage(), Toast.LENGTH_LONG).show());
                }
            }
        }).start();
    }

    private String queryDisplayName(Uri uri) {
        String name = "Imported Lung Audio";
        try (Cursor c = requireContext().getContentResolver().query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) name = c.getString(idx).replace(".wav", "");
            }
        } catch (Exception ignored) {}
        return name;
    }
}
