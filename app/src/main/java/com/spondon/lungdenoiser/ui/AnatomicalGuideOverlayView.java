package com.spondon.lungdenoiser.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;

/**
 * Draws anatomical ribcage/lung placement guide and a blue stethoscope target reticle
 * over the CameraX Tutorial preview.
 */
public class AnatomicalGuideOverlayView extends View {

    public static final int POS_LEFT_UPPER = 0;
    public static final int POS_RIGHT_UPPER = 1;
    public static final int POS_LOWER_BASE = 2;

    private int position = POS_LEFT_UPPER;

    private final Paint silhouettePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringOuterPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringInnerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public AnatomicalGuideOverlayView(Context context) {
        super(context);
        init();
    }

    public AnatomicalGuideOverlayView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        silhouettePaint.setStyle(Paint.Style.STROKE);
        silhouettePaint.setColor(Color.argb(110, 147, 197, 253));
        silhouettePaint.setStrokeWidth(3f);
        silhouettePaint.setPathEffect(new DashPathEffect(new float[]{12f, 10f}, 0));

        ringOuterPaint.setStyle(Paint.Style.STROKE);
        ringOuterPaint.setColor(Color.argb(200, 96, 165, 250));
        ringOuterPaint.setStrokeWidth(4f);

        ringInnerPaint.setStyle(Paint.Style.FILL);
        ringInnerPaint.setColor(Color.argb(55, 59, 130, 246));

        dotPaint.setStyle(Paint.Style.FILL);
        dotPaint.setColor(Color.parseColor("#60A5FA"));

        labelBgPaint.setStyle(Paint.Style.FILL);
        labelBgPaint.setColor(Color.argb(200, 11, 18, 32));

        labelTextPaint.setColor(Color.WHITE);
        labelTextPaint.setTextSize(30f);
        labelTextPaint.setFakeBoldText(true);
        labelTextPaint.setTextAlign(Paint.Align.CENTER);
    }

    public void setTargetPosition(int pos) {
        this.position = pos;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;

        // Subtle torso & left/right lung outline centered in preview
        float cx = w * 0.5f;
        float topY = h * 0.25f;
        float lungH = h * 0.48f;
        float lungW = w * 0.22f;

        Path leftLung = new Path();
        leftLung.moveTo(cx - w * 0.04f, topY + lungH * 0.1f);
        leftLung.quadTo(cx - lungW * 1.15f, topY + lungH * 0.12f, cx - lungW * 1.2f, topY + lungH * 0.85f);
        leftLung.quadTo(cx - lungW * 0.6f, topY + lungH, cx - w * 0.04f, topY + lungH * 0.85f);
        leftLung.close();
        canvas.drawPath(leftLung, silhouettePaint);

        Path rightLung = new Path();
        rightLung.moveTo(cx + w * 0.04f, topY + lungH * 0.1f);
        rightLung.quadTo(cx + lungW * 1.15f, topY + lungH * 0.12f, cx + lungW * 1.2f, topY + lungH * 0.85f);
        rightLung.quadTo(cx + lungW * 0.6f, topY + lungH, cx + w * 0.04f, topY + lungH * 0.85f);
        rightLung.close();
        canvas.drawPath(rightLung, silhouettePaint);

        float tx, ty;
        String label;
        if (position == POS_LEFT_UPPER) {
            tx = cx + w * 0.15f; // Viewer's right = patient's anatomical left in front camera
            ty = topY + lungH * 0.32f;
            label = "Left Upper Lobe (2nd ICS)";
        } else if (position == POS_RIGHT_UPPER) {
            tx = cx - w * 0.15f;
            ty = topY + lungH * 0.32f;
            label = "Right Upper Lobe (2nd ICS)";
        } else {
            tx = cx + w * 0.17f;
            ty = topY + lungH * 0.72f;
            label = "Lower Base (6th–8th ICS)";
        }

        float r = Math.min(w, h) * 0.085f;
        canvas.drawCircle(tx, ty, r, ringInnerPaint);
        canvas.drawCircle(tx, ty, r, ringOuterPaint);
        canvas.drawCircle(tx, ty, r * 0.25f, dotPaint);

        float textW = labelTextPaint.measureText(label) + 40f;
        float badgeY = h * 0.84f;
        canvas.drawRoundRect(cx - textW / 2f, badgeY - 34f, cx + textW / 2f, badgeY + 14f, 24f, 24f, labelBgPaint);
        canvas.drawText(label, cx, badgeY, labelTextPaint);
    }
}
