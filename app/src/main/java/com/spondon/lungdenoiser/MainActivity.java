package com.spondon.lungdenoiser;

import android.os.Bundle;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.spondon.lungdenoiser.audio.AudioPlayerManager;
import com.spondon.lungdenoiser.ui.LibraryFragment;
import com.spondon.lungdenoiser.ui.LiveAudioFragment;
import com.spondon.lungdenoiser.ui.PatientsFragment;
import com.spondon.lungdenoiser.ui.TutorialFragment;

public class MainActivity extends AppCompatActivity {

    private BottomNavigationView bottomNav;
    private TextView tvTopStatusBadge;

    private final TutorialFragment tutorialFragment = new TutorialFragment();
    private final LiveAudioFragment liveAudioFragment = new LiveAudioFragment();
    private final LibraryFragment libraryFragment = new LibraryFragment();
    private final PatientsFragment patientsFragment = new PatientsFragment();
    private Fragment activeFragment = tutorialFragment;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        bottomNav = findViewById(R.id.bottomNav);
        tvTopStatusBadge = findViewById(R.id.tvTopStatusBadge);

        getSupportFragmentManager().beginTransaction()
                .add(R.id.fragmentContainer, patientsFragment, "patients").hide(patientsFragment)
                .add(R.id.fragmentContainer, libraryFragment, "library").hide(libraryFragment)
                .add(R.id.fragmentContainer, liveAudioFragment, "live").hide(liveAudioFragment)
                .add(R.id.fragmentContainer, tutorialFragment, "tutorial")
                .commit();

        bottomNav.setOnItemSelectedListener(item -> {
            int id = item.getItemId();
            if (id == R.id.nav_tutorial) {
                switchFragment(tutorialFragment);
                return true;
            } else if (id == R.id.nav_live) {
                switchFragment(liveAudioFragment);
                return true;
            } else if (id == R.id.nav_library) {
                libraryFragment.refreshList();
                switchFragment(libraryFragment);
                return true;
            } else if (id == R.id.nav_patients) {
                patientsFragment.refreshList();
                switchFragment(patientsFragment);
                return true;
            }
            return false;
        });
    }

    private void switchFragment(Fragment target) {
        if (target == activeFragment) return;
        getSupportFragmentManager().beginTransaction()
                .hide(activeFragment)
                .show(target)
                .commit();
        activeFragment = target;
    }

    public void navigateToTab(int navItemId) {
        bottomNav.setSelectedItemId(navItemId);
    }

    public void updateTopDeviceBadge(boolean espConnected) {
        if (tvTopStatusBadge == null) return;
        tvTopStatusBadge.setText(espConnected ? R.string.badge_esp_connected : R.string.badge_on_device);
        tvTopStatusBadge.setBackgroundResource(espConnected ? R.drawable.bg_pill_success : R.drawable.bg_pill_neutral);
        tvTopStatusBadge.setTextColor(ContextCompat.getColor(this,
                espConnected ? R.color.success : R.color.text_secondary));
    }

    public void notifyLibraryUpdated() {
        libraryFragment.refreshList();
        patientsFragment.refreshList();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        AudioPlayerManager.getInstance().stop();
    }
}
