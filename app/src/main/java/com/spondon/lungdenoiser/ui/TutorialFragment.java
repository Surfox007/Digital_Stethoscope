package com.spondon.lungdenoiser.ui;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.google.android.material.button.MaterialButton;
import com.google.common.util.concurrent.ListenableFuture;
import com.spondon.lungdenoiser.MainActivity;
import com.spondon.lungdenoiser.R;

public class TutorialFragment extends Fragment {

    private PreviewView cameraPreviewView;
    private AnatomicalGuideOverlayView anatomicalOverlay;
    private MaterialButton btnEnableCamera;
    private TextView tvCameraStatusTitle;
    private TextView tvCameraStatusHint;

    private TextView chipLeftUpper;
    private TextView chipRightUpper;
    private TextView chipLowerBase;

    private final ActivityResultLauncher<String> cameraPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) {
                    startCameraGuide();
                } else {
                    Toast.makeText(requireContext(), "Camera permission denied", Toast.LENGTH_SHORT).show();
                }
            });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_tutorial, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        cameraPreviewView = view.findViewById(R.id.cameraPreviewView);
        anatomicalOverlay = view.findViewById(R.id.anatomicalOverlay);
        btnEnableCamera = view.findViewById(R.id.btnEnableCamera);
        tvCameraStatusTitle = view.findViewById(R.id.tvCameraStatusTitle);
        tvCameraStatusHint = view.findViewById(R.id.tvCameraStatusHint);

        chipLeftUpper = view.findViewById(R.id.chipLeftUpper);
        chipRightUpper = view.findViewById(R.id.chipRightUpper);
        chipLowerBase = view.findViewById(R.id.chipLowerBase);

        chipLeftUpper.setOnClickListener(v -> selectChestSpot(AnatomicalGuideOverlayView.POS_LEFT_UPPER));
        chipRightUpper.setOnClickListener(v -> selectChestSpot(AnatomicalGuideOverlayView.POS_RIGHT_UPPER));
        chipLowerBase.setOnClickListener(v -> selectChestSpot(AnatomicalGuideOverlayView.POS_LOWER_BASE));

        btnEnableCamera.setOnClickListener(v -> {
            if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA)
                    == PackageManager.PERMISSION_GRANTED) {
                startCameraGuide();
            } else {
                cameraPermissionLauncher.launch(Manifest.permission.CAMERA);
            }
        });

        view.findViewById(R.id.btnReadyLive).setOnClickListener(v -> {
            if (getActivity() instanceof MainActivity) {
                ((MainActivity) getActivity()).navigateToTab(R.id.nav_live);
            }
        });

        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED) {
            startCameraGuide();
        }
    }

    private void selectChestSpot(int pos) {
        anatomicalOverlay.setTargetPosition(pos);
        updateChip(chipLeftUpper, pos == AnatomicalGuideOverlayView.POS_LEFT_UPPER);
        updateChip(chipRightUpper, pos == AnatomicalGuideOverlayView.POS_RIGHT_UPPER);
        updateChip(chipLowerBase, pos == AnatomicalGuideOverlayView.POS_LOWER_BASE);
    }

    private void updateChip(TextView tv, boolean selected) {
        tv.setBackgroundResource(selected ? R.drawable.bg_chip_selected : R.drawable.bg_tutorial_chip_unselected);
        tv.setTextColor(ContextCompat.getColor(requireContext(), selected ? R.color.white : R.color.brand_primary_light));
    }

    private void startCameraGuide() {
        btnEnableCamera.setVisibility(View.GONE);
        cameraPreviewView.setVisibility(View.VISIBLE);
        tvCameraStatusTitle.setText(R.string.camera_active_title);
        tvCameraStatusHint.setText(R.string.camera_active_hint);

        ListenableFuture<ProcessCameraProvider> future = ProcessCameraProvider.getInstance(requireContext());
        future.addListener(() -> {
            try {
                ProcessCameraProvider provider = future.get();
                Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(cameraPreviewView.getSurfaceProvider());
                CameraSelector selector = CameraSelector.DEFAULT_FRONT_CAMERA;
                provider.unbindAll();
                provider.bindToLifecycle(getViewLifecycleOwner(), selector, preview);
            } catch (Exception e) {
                // Fallback safely if emulator lacks front camera
                try {
                    ProcessCameraProvider provider = future.get();
                    Preview preview = new Preview.Builder().build();
                    preview.setSurfaceProvider(cameraPreviewView.getSurfaceProvider());
                    provider.unbindAll();
                    provider.bindToLifecycle(getViewLifecycleOwner(), CameraSelector.DEFAULT_BACK_CAMERA, preview);
                } catch (Exception ignored) {
                    tvCameraStatusTitle.setText("Placement guide");
                    tvCameraStatusHint.setText("Camera unavailable on this device. Follow the target ring.");
                }
            }
        }, ContextCompat.getMainExecutor(requireContext()));
    }
}
