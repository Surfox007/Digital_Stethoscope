package com.spondon.lungdenoiser.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;

import com.spondon.lungdenoiser.audio.AudioDSP;

/**
 * Renders a navy-to-blue STFT spectrogram (45 Hz to 4 kHz) for inspecting
 * noise removal before & after ML extraction.
 */
public class SpectrogramView extends View {

    private Bitmap bitmap;
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Rect dstRect = new Rect();

    public SpectrogramView(Context context) {
        super(context);
    }

    public SpectrogramView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
    }

    public void setAudioSamples(float[] samples) {
        if (samples == null || samples.length < AudioDSP.N_FFT) {
            bitmap = null;
            invalidate();
            return;
        }
        AudioDSP.StftData stft = AudioDSP.stft(samples);
        int frames = stft.numFrames;
        if (frames == 0) return;

        // Display bins 1..128 (31 Hz to 4000 Hz)
        int maxBin = 128;
        int w = Math.min(260, frames);
        int h = maxBin;
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);

        double maxDb = -120;
        double minDb = 0;
        double[][] db = new double[h][w];
        for (int x = 0; x < w; x++) {
            int t = (int) ((long) x * frames / w);
            for (int y = 0; y < h; y++) {
                int bin = h - y; // top = high freq
                double val = 20.0 * Math.log10(stft.mag[bin][t] + 1e-6);
                db[y][x] = val;
                if (val > maxDb) maxDb = val;
            }
        }
        minDb = maxDb - 65.0;

        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                double norm = (db[y][x] - minDb) / 65.0;
                norm = Math.max(0.0, Math.min(1.0, norm));
                bmp.setPixel(x, y, mapBlueColor(norm));
            }
        }
        this.bitmap = bmp;
        invalidate();
    }

    private int mapBlueColor(double v) {
        // Deep navy -> brand blue -> sky -> near white
        if (v < 0.25) {
            float t = (float) (v / 0.25);
            return Color.rgb((int) (11 + 19 * t), (int) (18 + 40 * t), (int) (32 + 106 * t));
        } else if (v < 0.6) {
            float t = (float) ((v - 0.25) / 0.35);
            return Color.rgb((int) (30 - 1 * t), (int) (58 + 20 * t), (int) (138 + 78 * t));
        } else if (v < 0.85) {
            float t = (float) ((v - 0.6) / 0.25);
            return Color.rgb((int) (29 - 15 * t), (int) (78 + 87 * t), (int) (216 + 17 * t));
        } else {
            float t = (float) ((v - 0.85) / 0.15);
            return Color.rgb((int) (14 + 210 * t), (int) (165 + 77 * t), (int) (233 + 21 * t));
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (bitmap != null) {
            dstRect.set(0, 0, getWidth(), getHeight());
            canvas.drawBitmap(bitmap, null, dstRect, paint);
        } else {
            canvas.drawColor(Color.parseColor("#0B1220"));
        }
    }
}
