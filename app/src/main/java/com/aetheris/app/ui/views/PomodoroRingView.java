package com.aetheris.app.ui.views;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.aetheris.app.R;

/**
 * Minimalist, silky-smooth circular progress ring for the Pomodoro focus timer.
 */
public class PomodoroRingView extends View {
    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint progressPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint innerRingPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF arcBounds = new RectF();

    private float progress = 1f; // 0f to 1f
    private boolean isBreakPhase = false;
    private float strokeWidthPx;

    public PomodoroRingView(Context context) {
        super(context);
        init(context);
    }

    public PomodoroRingView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public PomodoroRingView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(Context context) {
        float density = context.getResources().getDisplayMetrics().density;
        strokeWidthPx = 11f * density;

        trackPaint.setStyle(Paint.Style.STROKE);
        trackPaint.setStrokeWidth(strokeWidthPx);
        trackPaint.setColor(ContextCompat.getColor(context, R.color.aetheris_surface_alt));

        progressPaint.setStyle(Paint.Style.STROKE);
        progressPaint.setStrokeWidth(strokeWidthPx);
        progressPaint.setStrokeCap(Paint.Cap.ROUND);
        progressPaint.setColor(ContextCompat.getColor(context, R.color.aetheris_teal));

        innerRingPaint.setStyle(Paint.Style.STROKE);
        innerRingPaint.setStrokeWidth(1.2f * density);
        innerRingPaint.setColor(ContextCompat.getColor(context, R.color.aetheris_divider));

        dotPaint.setStyle(Paint.Style.FILL);
        dotPaint.setColor(ContextCompat.getColor(context, R.color.aetheris_teal));
    }

    public void setProgress(float progress, boolean isBreakPhase) {
        this.progress = Math.max(0f, Math.min(1f, progress));
        if (this.isBreakPhase != isBreakPhase) {
            this.isBreakPhase = isBreakPhase;
            int color = ContextCompat.getColor(getContext(),
                    isBreakPhase ? R.color.aetheris_coral : R.color.aetheris_teal);
            progressPaint.setColor(color);
            dotPaint.setColor(color);
        }
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        float size = Math.min(w, h);
        float pad = strokeWidthPx * 1.15f;
        float cx = w / 2f;
        float cy = h / 2f;
        float r = (size / 2f) - pad;

        arcBounds.set(cx - r, cy - r, cx + r, cy + r);

        // Subtle inner dial hairline for tactile minimalism
        canvas.drawCircle(cx, cy, r - strokeWidthPx * 1.5f, innerRingPaint);

        // Soft background track
        canvas.drawOval(arcBounds, trackPaint);

        // Active sweep
        float sweep = 360f * progress;
        if (sweep > 0.5f) {
            canvas.drawArc(arcBounds, -90f, sweep, false, progressPaint);
        }

        // Tiny leading sun/dot marker at the tip of the arc
        double angleRad = Math.toRadians(-90.0 + sweep);
        float dx = (float) (cx + r * Math.cos(angleRad));
        float dy = (float) (cy + r * Math.sin(angleRad));
        canvas.drawCircle(dx, dy, strokeWidthPx * 0.28f, dotPaint);
    }
}
