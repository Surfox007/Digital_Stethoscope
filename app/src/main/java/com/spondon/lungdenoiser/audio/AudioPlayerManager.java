package com.spondon.lungdenoiser.audio;

import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.IOException;

/**
 * Full-featured WAV playback manager across Live Audio, Library, and Reports.
 * Supports play, pause, resume, seek-to-any-point, playback speed, looping, and live progress ticks.
 */
public class AudioPlayerManager {

    public interface OnStateListener {
        void onStopped();
    }

    public interface OnPlaybackProgressListener {
        void onProgress(int positionMs, int durationMs);
        void onStateChanged(boolean isPlaying, boolean isPaused);
        void onCompleted();
    }

    private static AudioPlayerManager instance;
    private MediaPlayer player;
    private String currentTag;
    private File currentFile;
    private OnStateListener currentListener;
    private OnPlaybackProgressListener progressListener;
    private boolean paused = false;
    private boolean looping = false;
    private float playbackSpeed = 1.0f;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable progressTicker = new Runnable() {
        @Override
        public void run() {
            MediaPlayer p;
            OnPlaybackProgressListener pl;
            synchronized (AudioPlayerManager.this) {
                p = player;
                pl = progressListener;
            }
            if (p != null) {
                try {
                    if (p.isPlaying()) {
                        int pos = p.getCurrentPosition();
                        int dur = Math.max(1, p.getDuration());
                        if (pl != null) pl.onProgress(pos, dur);
                        handler.postDelayed(this, 33);
                    }
                } catch (Exception ignored) {}
            }
        }
    };

    private AudioPlayerManager() {}

    public static synchronized AudioPlayerManager getInstance() {
        if (instance == null) {
            instance = new AudioPlayerManager();
        }
        return instance;
    }

    public synchronized boolean isPlayingTag(String tag) {
        return player != null && player.isPlaying() && tag != null && tag.equals(currentTag);
    }

    public synchronized boolean isActiveTag(String tag) {
        return player != null && tag != null && tag.equals(currentTag);
    }

    public synchronized boolean isPlaying() {
        try {
            return player != null && player.isPlaying();
        } catch (Exception e) {
            return false;
        }
    }

    public synchronized boolean isPaused() {
        return paused && player != null;
    }

    public synchronized int getCurrentPositionMs() {
        try {
            return player != null ? player.getCurrentPosition() : 0;
        } catch (Exception e) {
            return 0;
        }
    }

    public synchronized int getDurationMs() {
        try {
            return player != null ? Math.max(0, player.getDuration()) : 0;
        } catch (Exception e) {
            return 0;
        }
    }

    public synchronized float getPlaybackSpeed() {
        return playbackSpeed;
    }

    public synchronized boolean isLooping() {
        return looping;
    }

    public synchronized void togglePlay(File file, String tag, OnStateListener listener) throws IOException {
        if (isPlayingTag(tag)) {
            stop();
            return;
        }
        playFrom(file, tag, 0, listener, null);
    }

    public synchronized void playOrResume(File file, String tag, int startMs,
                                          OnPlaybackProgressListener listener) throws IOException {
        if (isActiveTag(tag) && paused && player != null) {
            resume();
            return;
        }
        if (isPlayingTag(tag)) {
            pause();
            return;
        }
        playFrom(file, tag, startMs, null, listener);
    }

    public synchronized void playFrom(File file, String tag, int startMs,
                                      OnStateListener stopListener,
                                      OnPlaybackProgressListener progListener) throws IOException {
        stop();
        if (file == null || !file.exists()) {
            throw new IOException("Audio file not found");
        }
        currentTag = tag;
        currentFile = file;
        currentListener = stopListener;
        progressListener = progListener;
        paused = false;

        player = new MediaPlayer();
        player.setDataSource(file.getAbsolutePath());
        player.setLooping(looping);
        player.setOnCompletionListener(mp -> {
            if (!looping) {
                OnPlaybackProgressListener pl;
                synchronized (AudioPlayerManager.this) {
                    paused = false;
                    pl = progressListener;
                }
                handler.removeCallbacks(progressTicker);
                if (pl != null) {
                    pl.onProgress(0, getDurationMs());
                    pl.onStateChanged(false, false);
                    pl.onCompleted();
                }
                stop();
            }
        });
        player.prepare();
        applySpeedLocked();
        if (startMs > 0 && startMs < player.getDuration()) {
            player.seekTo(startMs);
        }
        player.start();
        if (progressListener != null) {
            progressListener.onStateChanged(true, false);
            progressListener.onProgress(player.getCurrentPosition(), Math.max(1, player.getDuration()));
        }
        handler.removeCallbacks(progressTicker);
        handler.post(progressTicker);
    }

    public synchronized void pause() {
        if (player != null) {
            try {
                if (player.isPlaying()) {
                    player.pause();
                    paused = true;
                    handler.removeCallbacks(progressTicker);
                    if (progressListener != null) {
                        progressListener.onStateChanged(false, true);
                    }
                }
            } catch (Exception ignored) {}
        }
    }

    public synchronized void resume() {
        if (player != null && paused) {
            try {
                paused = false;
                applySpeedLocked();
                player.start();
                if (progressListener != null) {
                    progressListener.onStateChanged(true, false);
                }
                handler.removeCallbacks(progressTicker);
                handler.post(progressTicker);
            } catch (Exception ignored) {}
        }
    }

    public synchronized void seekTo(int positionMs) {
        if (player != null) {
            try {
                int dur = Math.max(0, player.getDuration());
                int clamped = Math.max(0, Math.min(dur, positionMs));
                player.seekTo(clamped);
                if (progressListener != null) {
                    progressListener.onProgress(clamped, Math.max(1, dur));
                }
            } catch (Exception ignored) {}
        }
    }

    public synchronized void seekRelative(int deltaMs) {
        if (player != null) {
            seekTo(getCurrentPositionMs() + deltaMs);
        }
    }

    public synchronized void setPlaybackSpeed(float speed) {
        this.playbackSpeed = Math.max(0.5f, Math.min(2.0f, speed));
        applySpeedLocked();
    }

    public synchronized void setLooping(boolean looping) {
        this.looping = looping;
        if (player != null) {
            try {
                player.setLooping(looping);
            } catch (Exception ignored) {}
        }
    }

    private void applySpeedLocked() {
        if (player != null) {
            try {
                PlaybackParams params = player.getPlaybackParams();
                params.setSpeed(playbackSpeed);
                player.setPlaybackParams(params);
            } catch (Exception ignored) {}
        }
    }

    public synchronized void stop() {
        handler.removeCallbacks(progressTicker);
        paused = false;
        if (player != null) {
            try {
                if (player.isPlaying()) player.stop();
            } catch (Exception ignored) {}
            try {
                player.release();
            } catch (Exception ignored) {}
            player = null;
        }
        currentTag = null;
        currentFile = null;
        if (progressListener != null) {
            OnPlaybackProgressListener pl = progressListener;
            progressListener = null;
            pl.onStateChanged(false, false);
        }
        if (currentListener != null) {
            OnStateListener l = currentListener;
            currentListener = null;
            l.onStopped();
        }
    }
}
