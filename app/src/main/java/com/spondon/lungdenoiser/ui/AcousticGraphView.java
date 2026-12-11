package com.spondon.lungdenoiser.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.Nullable;

import com.spondon.lungdenoiser.audio.AudioDSP;

import java.util.Locale;

/**
 * Interactive Acoustic Frequency & Waveform Graph:
 *  - Live streaming mode during 20s recording
 *  - Review mode with selectable Raw Audio, Real (Pure) Lung Audio, or Compare Overlay
 *  - Scrubbable playhead cursor: tap or drag anywhere to play from any point
 *  - Dynamic 16-band frequency spectrum pills along bottom
 */
public class AcousticGraphView extends View {

    public static final int MODE_PURE = 0;
    public static final int MODE_RAW = 1;
    public static final int MODE_COMPARE = 2;

    public interface OnSeekListener {
        void onSeek(float progress, boolean isFinished);
    }

    private static final int WAVE_POINTS = 240;

    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint wavePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rawWavePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint axisPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint playheadPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint playheadBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint legendPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private float[] liveWaveform = new float[160];
    private float[] rawWave = new float[WAVE_POINTS];
    private float[] pureWave = new float[WAVE_POINTS];
    private float[] rawFullSamples;
    private float[] pureFullSamples;

    private float[] spectrum16 = new float[16];
    private boolean reviewMode = false;
    private int graphMode = MODE_PURE;
    private float playheadProgress = 0f;
    private double durationSec = 20.0;
    private OnSeekListener seekListener;

    private final int[] barColors = {
            Color.parseColor("#1E3A8A"), Color.parseColor("#1E3A8A"),
            Color.parseColor("#1E40AF"), Color.parseColor("#1E40AF"),
            Color.parseColor("#1D4ED8"), Color.parseColor("#1D4ED8"),
            Color.parseColor("#2563EB"), Color.parseColor("#2563EB"),
            Color.parseColor("#3B82F6"), Color.parseColor("#3B82F6"),
            Color.parseColor("#0284C7"), Color.parseColor("#0284C7"),
            Color.parseColor("#0EA5E9"), Color.parseColor("#0EA5E9"),
            Color.parseColor("#38BDF8"), Color.parseColor("#38BDF8")
    };

    public AcousticGraphView(Context context) {
        super(context);
        init();
    }

    public AcousticGraphView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        gridPaint.setColor(Color.parseColor("#E2E8F0"));
        gridPaint.setStrokeWidth(1.5f);

        wavePaint.setStyle(Paint.Style.STROKE);
        wavePaint.setColor(Color.parseColor("#1D4ED8"));
        wavePaint.setStrokeWidth(4.2f);
        wavePaint.setStrokeCap(Paint.Cap.ROUND);
        wavePaint.setStrokeJoin(Paint.Join.ROUND);

        rawWavePaint.setStyle(Paint.Style.STROKE);
        rawWavePaint.setColor(Color.parseColor("#64748B"));
        rawWavePaint.setStrokeWidth(3.2f);
        rawWavePaint.setStrokeCap(Paint.Cap.ROUND);
        rawWavePaint.setStrokeJoin(Paint.Join.ROUND);

        fillPaint.setStyle(Paint.Style.FILL);
        barPaint.setStyle(Paint.Style.FILL);

        axisPaint.setColor(Color.parseColor("#94A3B8"));
        axisPaint.setTextSize(25f);

        playheadPaint.setColor(Color.parseColor("#0F172A"));
        playheadPaint.setStrokeWidth(4f);
        playheadPaint.setStyle(Paint.Style.FILL_AND_STROKE);

        playheadBgPaint.setColor(Color.parseColor("#1D4ED8"));
        playheadBgPaint.setStyle(Paint.Style.FILL);

        legendPaint.setTextSize(24f);
        legendPaint.setFakeBoldText(true);

        resetIdle();
    }

    public void setOnSeekListener(OnSeekListener listener) {
        this.seekListener = listener;
    }

    public void resetIdle() {
        reviewMode = false;
        playheadProgress = 0f;
        rawFullSamples = null;
        pureFullSamples = null;
        for (int i = 0; i < liveWaveform.length; i++) {
            double x = i / (double) liveWaveform.length;
            liveWaveform[i] = (float) (0.12 * Math.sin(x * Math.PI * 4.0) * Math.sin(x * Math.PI));
        }
        for (int i = 0; i < 16; i++) {
            spectrum16[i] = 0.12f;
        }
        invalidate();
    }

    public void updateSignal(float[] samples, float[] bands16) {
        reviewMode = false;
        if (samples != null && samples.length > 0) {
            int n = liveWaveform.length;
            int step = Math.max(1, samples.length / n);
            for (int i = 0; i < n; i++) {
                int idx = Math.min(samples.length - 1, i * step);
                liveWaveform[i] = Math.max(-1f, Math.min(1f, samples[idx] * 2.5f));
            }
        }
        if (bands16 != null && bands16.length == 16) {
            System.arraycopy(bands16, 0, spectrum16, 0, 16);
        }
        invalidate();
    }

    public void setReviewWaveforms(float[] rawSamples, float[] pureSamples, double durationSec) {
        this.reviewMode = true;
        this.rawFullSamples = rawSamples;
        this.pureFullSamples = pureSamples;
        this.durationSec = Math.max(0.1, durationSec);
        this.rawWave = AudioDSP.downsampleWaveform(rawSamples, WAVE_POINTS);
        this.pureWave = (pureSamples != null && pureSamples.length > 0)
                ? AudioDSP.downsampleWaveform(pureSamples, WAVE_POINTS)
                : new float[WAVE_POINTS];
        updateSpectrumAtProgress(playheadProgress);
        invalidate();
    }

    public void setGraphMode(int mode) {
        this.graphMode = mode;
        setPureWaveColor(mode != MODE_RAW);
        if (reviewMode) {
            updateSpectrumAtProgress(playheadProgress);
        }
        invalidate();
    }

    public int getGraphMode() {
        return graphMode;
    }

    public void setPlayheadProgress(float progress) {
        this.playheadProgress = Math.max(0f, Math.min(1f, progress));
        if (reviewMode) {
            updateSpectrumAtProgress(this.playheadProgress);
        }
        invalidate();
    }

    private void updateSpectrumAtProgress(float progress) {
        float[] src = (graphMode == MODE_RAW || pureFullSamples == null || pureFullSamples.length < AudioDSP.N_FFT)
                ? rawFullSamples : pureFullSamples;
        if (src == null || src.length < AudioDSP.N_FFT) return;
        int center = Math.round(progress * (src.length - AudioDSP.N_FFT));
        center = Math.max(0, Math.min(src.length - AudioDSP.N_FFT, center));
        float[] win = new float[AudioDSP.N_FFT];
        System.arraycopy(src, center, win, 0, AudioDSP.N_FFT);
        float[] bands = AudioDSP.compute16BandSpectrum(win);
        System.arraycopy(bands, 0, spectrum16, 0, 16);
    }

    public void setPureWaveColor(boolean isPure) {
        wavePaint.setColor(isPure ? Color.parseColor("#1D4ED8") : Color.parseColor("#2563EB"));
        invalidate();
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!reviewMode || getWidth() <= 0) {
            return super.onTouchEvent(event);
        }
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE
                || action == MotionEvent.ACTION_UP) {
            if (getParent() != null) {
                getParent().requestDisallowInterceptTouchEvent(action != MotionEvent.ACTION_UP);
            }
            float p = Math.max(0f, Math.min(1f, event.getX() / getWidth()));
            setPlayheadProgress(p);
            if (seekListener != null) {
                seekListener.onSeek(p, action == MotionEvent.ACTION_UP);
            }
            return true;
        }
        return super.onTouchEvent(event);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;

        float graphBottom = h - 54f;
        float midY = graphBottom * 0.5f;

        // Subtle grid
        for (int i = 1; i <= 3; i++) {
            float y = graphBottom * i / 4f;
            canvas.drawLine(0, y, w, y, gridPaint);
        }
        for (int i = 1; i <= 3; i++) {
            float x = w * i / 4f;
            canvas.drawLine(x, 0, x, graphBottom, gridPaint);
        }

        float amp = graphBottom * 0.40f;

        if (!reviewMode) {
            drawSmoothWave(canvas, liveWaveform, w, midY, amp, wavePaint, true,
                    Color.argb(60, 37, 99, 235), Color.argb(10, 37, 99, 235));
        } else {
            boolean hasPure = pureFullSamples != null && pureFullSamples.length > 0;
            if (graphMode == MODE_RAW || !hasPure) {
                rawWavePaint.setAlpha(240);
                drawSmoothWave(canvas, rawWave, w, midY, amp, rawWavePaint, true,
                        Color.argb(50, 100, 116, 139), Color.argb(8, 100, 116, 139));
            } else if (graphMode == MODE_COMPARE) {
                rawWavePaint.setAlpha(125);
                drawSmoothWave(canvas, rawWave, w, midY, amp, rawWavePaint, false, 0, 0);
                drawSmoothWave(canvas, pureWave, w, midY, amp, wavePaint, true,
                        Color.argb(60, 29, 78, 216), Color.argb(10, 29, 78, 216));

                legendPaint.setColor(Color.parseColor("#64748B"));
                canvas.drawText("— Raw", 12f, 26f, legendPaint);
                legendPaint.setColor(Color.parseColor("#1D4ED8"));
                canvas.drawText("— Cleaned", 105f, 26f, legendPaint);
            } else {
                drawSmoothWave(canvas, pureWave, w, midY, amp, wavePaint, true,
                        Color.argb(60, 29, 78, 216), Color.argb(10, 29, 78, 216));
            }

            // Draw interactive playhead cursor
            float px = Math.max(4f, Math.min(w - 4f, playheadProgress * w));
            canvas.drawLine(px, 0, px, graphBottom, playheadPaint);
            canvas.drawCircle(px, 10f, 8f, playheadBgPaint);
            canvas.drawCircle(px, graphBottom - 10f, 8f, playheadBgPaint);

            // Time indicator near playhead
            double curSec = playheadProgress * durationSec;
            String timeTxt = String.format(Locale.US, "%.1fs", curSec);
            axisPaint.setTextAlign(px > w * 0.82f ? Paint.Align.RIGHT : Paint.Align.LEFT);
            float tx = px > w * 0.82f ? px - 12f : px + 12f;
            canvas.drawText(timeTxt, tx, 28f, axisPaint);
        }

        // 16 frequency spectrum pills along bottom
        float slotW = w / 16f;
        float barBaseY = h - 30f;
        float maxBarH = 26f;
        for (int b = 0; b < 16; b++) {
            barPaint.setColor(barColors[b]);
            float bh = Math.max(7f, spectrum16[b] * maxBarH);
            float left = b * slotW + slotW * 0.16f;
            float right = (b + 1) * slotW - slotW * 0.16f;
            canvas.drawRoundRect(left, barBaseY - bh, right, barBaseY, 6f, 6f, barPaint);
        }

        // Frequency axis labels
        axisPaint.setTextAlign(Paint.Align.LEFT);
        canvas.drawText("50 Hz", 4f, h - 4f, axisPaint);
        axisPaint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText("500 Hz", w * 0.30f, h - 4f, axisPaint);
        canvas.drawText("1.5 kHz", w * 0.62f, h - 4f, axisPaint);
        axisPaint.setTextAlign(Paint.Align.RIGHT);
        canvas.drawText("4 kHz", w - 4f, h - 4f, axisPaint);
    }

    private void drawSmoothWave(Canvas canvas, float[] pts, float w, float midY, float amp,
                                Paint stroke, boolean withFill, int fillTopColor, int fillBottomColor) {
        if (pts == null || pts.length < 2) return;
        Path linePath = new Path();
        Path fillPath = new Path();
        float dx = w / Math.max(1, pts.length - 1);

        linePath.moveTo(0, midY - pts[0] * amp);
        fillPath.moveTo(0, midY);
        fillPath.lineTo(0, midY - pts[0] * amp);

        for (int i = 1; i < pts.length; i++) {
            float px = (i - 1) * dx;
            float py = midY - pts[i - 1] * amp;
            float cx = i * dx;
            float cy = midY - pts[i] * amp;
            float mx = (px + cx) * 0.5f;
            float my = (py + cy) * 0.5f;
            linePath.quadTo(px, py, mx, my);
            fillPath.quadTo(px, py, mx, my);
        }
        linePath.lineTo(w, midY - pts[pts.length - 1] * amp);
        fillPath.lineTo(w, midY - pts[pts.length - 1] * amp);
        fillPath.lineTo(w, midY);
        fillPath.close();

        if (withFill) {
            fillPaint.setShader(new LinearGradient(0, midY - amp, 0, midY + amp,
                    fillTopColor, fillBottomColor, Shader.TileMode.CLAMP));
            canvas.drawPath(fillPath, fillPaint);
        }
        canvas.drawPath(linePath, stroke);
    }
}
