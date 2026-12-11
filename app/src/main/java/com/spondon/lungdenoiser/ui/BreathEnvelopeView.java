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

import java.util.Locale;

/**
 * PPG / Breathing envelope: loudness of the recording over time (from AudioDSP.computeBreathEnvelope),
 * drawn on the same timeline as the waveform. Supports Raw, Cleaned, and Compare modes,
 * as well as touch-to-seek.
 */
public class BreathEnvelopeView extends View {

    public static final int MODE_PURE = 0;
    public static final int MODE_RAW = 1;
    public static final int MODE_COMPARE = 2;

    public interface OnSeekListener {
        void onSeek(float progress, boolean isFinished);
    }

    private static final int BLUE = Color.parseColor("#1D4ED8");
    private static final int SLATE = Color.parseColor("#64748B");

    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rawLinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint playheadPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint playheadDotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint axisPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint legendPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private float[] rawEnvelope;
    private float[] pureEnvelope;
    private int graphMode = MODE_PURE;
    private double durationSec = 20.0;
    private float playheadProgress = 0f;
    private OnSeekListener seekListener;

    public BreathEnvelopeView(Context context) {
        super(context);
        init();
    }

    public BreathEnvelopeView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        float density = getResources().getDisplayMetrics().density;

        gridPaint.setColor(Color.parseColor("#E2E8F0"));
        gridPaint.setStrokeWidth(1f * density);

        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setColor(BLUE);
        linePaint.setStrokeWidth(2f * density);
        linePaint.setStrokeCap(Paint.Cap.ROUND);
        linePaint.setStrokeJoin(Paint.Join.ROUND);

        rawLinePaint.setStyle(Paint.Style.STROKE);
        rawLinePaint.setColor(SLATE);
        rawLinePaint.setStrokeWidth(1.6f * density);
        rawLinePaint.setStrokeCap(Paint.Cap.ROUND);
        rawLinePaint.setStrokeJoin(Paint.Join.ROUND);

        fillPaint.setStyle(Paint.Style.FILL);

        playheadPaint.setColor(Color.parseColor("#0F172A"));
        playheadPaint.setStrokeWidth(1.5f * density);

        playheadDotPaint.setColor(BLUE);
        playheadDotPaint.setStyle(Paint.Style.FILL);

        axisPaint.setColor(Color.parseColor("#94A3B8"));
        axisPaint.setTextSize(10f * density);

        legendPaint.setTextSize(10f * density);
        legendPaint.setFakeBoldText(true);

        resetIdle();
    }

    public void setOnSeekListener(OnSeekListener listener) {
        this.seekListener = listener;
    }

    public void resetIdle() {
        this.rawEnvelope = null;
        this.pureEnvelope = null;
        this.playheadProgress = 0f;
        invalidate();
    }

    /** Single-curve convenience setter. */
    public void setEnvelope(float[] points, double durationSec) {
        this.rawEnvelope = points;
        this.pureEnvelope = null;
        this.durationSec = Math.max(0.1, durationSec);
        invalidate();
    }

    /** Sets both raw and cleaned envelopes in [0, 1] spread evenly over durationSec. */
    public void setEnvelopes(float[] rawPoints, float[] purePoints, double durationSec) {
        this.rawEnvelope = rawPoints;
        this.pureEnvelope = purePoints;
        this.durationSec = Math.max(0.1, durationSec);
        invalidate();
    }

    public void setGraphMode(int mode) {
        this.graphMode = mode;
        invalidate();
    }

    public int getGraphMode() {
        return graphMode;
    }

    public void setPlayheadProgress(float progress) {
        this.playheadProgress = Math.max(0f, Math.min(1f, progress));
        invalidate();
    }

    private float[] getActiveEnvelope() {
        if (graphMode == MODE_RAW) {
            return rawEnvelope != null ? rawEnvelope : pureEnvelope;
        }
        return pureEnvelope != null ? pureEnvelope : rawEnvelope;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        float[] active = getActiveEnvelope();
        if (active == null || active.length < 2 || getWidth() <= 0) {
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

        float axisH = axisPaint.getTextSize() + 6f;
        float graphBottom = h - axisH;

        for (int i = 1; i <= 2; i++) {
            float y = graphBottom * i / 3f;
            canvas.drawLine(0, y, w, y, gridPaint);
        }
        for (int i = 1; i <= 3; i++) {
            float x = w * i / 4f;
            canvas.drawLine(x, 0, x, graphBottom, gridPaint);
        }

        float[] active = getActiveEnvelope();
        if (active == null || active.length < 2) {
            float mid = graphBottom * 0.55f;
            canvas.drawLine(0, mid, w, mid, gridPaint);
            axisPaint.setTextAlign(Paint.Align.CENTER);
            canvas.drawText("Record or load audio to see PPG / breathing envelope", w * 0.5f, mid - 12f, axisPaint);
        } else {
            float padTop = 8f;
            float usableH = Math.max(20f, graphBottom - padTop - 4f);

            if (graphMode == MODE_COMPARE && rawEnvelope != null && pureEnvelope != null
                    && rawEnvelope.length >= 2 && pureEnvelope.length >= 2) {
                drawCurve(canvas, rawEnvelope, w, graphBottom, padTop, usableH, rawLinePaint, false, 0, 0);
                drawCurve(canvas, pureEnvelope, w, graphBottom, padTop, usableH, linePaint, true,
                        Color.argb(55, 29, 78, 216), Color.argb(6, 29, 78, 216));

                // Compact legend
                float density = getResources().getDisplayMetrics().density;
                legendPaint.setTextAlign(Paint.Align.RIGHT);
                legendPaint.setColor(SLATE);
                canvas.drawText("Raw", w - 58f * density, 14f * density, legendPaint);
                legendPaint.setColor(BLUE);
                canvas.drawText("Cleaned", w - 6f * density, 14f * density, legendPaint);
            } else if (graphMode == MODE_RAW) {
                drawCurve(canvas, active, w, graphBottom, padTop, usableH, rawLinePaint, true,
                        Color.argb(45, 100, 116, 139), Color.argb(6, 100, 116, 139));
            } else {
                drawCurve(canvas, active, w, graphBottom, padTop, usableH, linePaint, true,
                        Color.argb(60, 29, 78, 216), Color.argb(6, 29, 78, 216));
            }

            float px = Math.max(4f, Math.min(w - 4f, playheadProgress * w));
            canvas.drawLine(px, 0, px, graphBottom, playheadPaint);
            int idx = Math.max(0, Math.min(active.length - 1, Math.round(playheadProgress * (active.length - 1))));
            float dotY = graphBottom - active[idx] * usableH;
            playheadDotPaint.setColor(graphMode == MODE_RAW ? SLATE : BLUE);
            canvas.drawCircle(px, dotY, 4f * getResources().getDisplayMetrics().density, playheadDotPaint);
        }

        float textY = h - 4f;
        axisPaint.setTextAlign(Paint.Align.LEFT);
        canvas.drawText("0s", 4f, textY, axisPaint);
        axisPaint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(String.format(Locale.US, "%.0fs", durationSec * 0.25), w * 0.25f, textY, axisPaint);
        canvas.drawText(String.format(Locale.US, "%.0fs", durationSec * 0.50), w * 0.50f, textY, axisPaint);
        canvas.drawText(String.format(Locale.US, "%.0fs", durationSec * 0.75), w * 0.75f, textY, axisPaint);
        axisPaint.setTextAlign(Paint.Align.RIGHT);
        canvas.drawText(String.format(Locale.US, "%.0fs", durationSec), w - 4f, textY, axisPaint);
    }

    private void drawCurve(Canvas canvas, float[] pts, float w, float graphBottom,
                           float padTop, float usableH, Paint stroke, boolean withFill,
                           int fillTopColor, int fillBotColor) {
        Path linePath = new Path();
        Path fillPath = new Path();
        float dx = w / Math.max(1, pts.length - 1);

        float y0 = graphBottom - pts[0] * usableH;
        linePath.moveTo(0, y0);
        fillPath.moveTo(0, graphBottom);
        fillPath.lineTo(0, y0);

        for (int i = 1; i < pts.length; i++) {
            float px = (i - 1) * dx;
            float py = graphBottom - pts[i - 1] * usableH;
            float cx = i * dx;
            float cy = graphBottom - pts[i] * usableH;
            float mx = (px + cx) * 0.5f;
            float my = (py + cy) * 0.5f;
            linePath.quadTo(px, py, mx, my);
            fillPath.quadTo(px, py, mx, my);
        }
        float yLast = graphBottom - pts[pts.length - 1] * usableH;
        linePath.lineTo(w, yLast);
        fillPath.lineTo(w, yLast);
        fillPath.lineTo(w, graphBottom);
        fillPath.close();

        if (withFill) {
            fillPaint.setShader(new LinearGradient(0, padTop, 0, graphBottom,
                    fillTopColor, fillBotColor, Shader.TileMode.CLAMP));
            canvas.drawPath(fillPath, fillPaint);
        }
        canvas.drawPath(linePath, stroke);
    }
}
