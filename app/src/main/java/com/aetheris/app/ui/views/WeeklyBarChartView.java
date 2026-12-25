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
import com.aetheris.app.model.DayStats;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * Calm editorial 7-day bar chart for reclaimed time inside Weekly Recap.
 */
public class WeeklyBarChartView extends View {
    private final Paint barBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint barFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint barTodayPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint valuePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    private final List<Integer> values = new ArrayList<>();
    private final List<String> labels = new ArrayList<>();

    public WeeklyBarChartView(Context context) {
        super(context);
        init(context);
    }

    public WeeklyBarChartView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public WeeklyBarChartView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(Context context) {
        float d = context.getResources().getDisplayMetrics().density;
        float sp = context.getResources().getDisplayMetrics().scaledDensity;

        barBgPaint.setColor(ContextCompat.getColor(context, R.color.aetheris_surface_alt));
        barFillPaint.setColor(ContextCompat.getColor(context, R.color.aetheris_teal_tint));
        barTodayPaint.setColor(ContextCompat.getColor(context, R.color.aetheris_teal));

        labelPaint.setColor(ContextCompat.getColor(context, R.color.aetheris_ink_secondary));
        labelPaint.setTextAlign(Paint.Align.CENTER);
        labelPaint.setTextSize(11.5f * sp);

        valuePaint.setColor(ContextCompat.getColor(context, R.color.aetheris_ink_tertiary));
        valuePaint.setTextAlign(Paint.Align.CENTER);
        valuePaint.setTextSize(10f * sp);
    }

    public void setData(List<DayStats> week) {
        values.clear();
        labels.clear();
        SimpleDateFormat labelFmt = new SimpleDateFormat("EE", Locale.US);
        Calendar cal = Calendar.getInstance();
        cal.add(Calendar.DAY_OF_YEAR, -6);
        for (int i = 0; i < 7; i++) {
            DayStats s = (week != null && i < week.size()) ? week.get(i) : null;
            values.add(s != null ? s.reclaimedMinutes : 0);
            String day = labelFmt.format(cal.getTime());
            labels.add(day.substring(0, Math.min(2, day.length())));
            cal.add(Calendar.DAY_OF_YEAR, 1);
        }
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (values.isEmpty()) return;

        float d = getResources().getDisplayMetrics().density;
        int w = getWidth();
        int h = getHeight();
        float topSpace = 22f * d;
        float bottomSpace = 26f * d;
        float chartH = Math.max(24f * d, h - topSpace - bottomSpace);
        float slotW = w / 7f;
        float barW = Math.min(28f * d, slotW * 0.52f);
        float radius = barW / 2f;

        int maxVal = 30;
        for (int v : values) {
            if (v > maxVal) maxVal = v;
        }

        for (int i = 0; i < 7; i++) {
            int val = values.get(i);
            float cx = slotW * i + slotW / 2f;
            float left = cx - barW / 2f;
            float right = cx + barW / 2f;

            // Soft full-height rail
            rect.set(left, topSpace, right, topSpace + chartH);
            canvas.drawRoundRect(rect, radius, radius, barBgPaint);

            // Value fill bar
            if (val > 0) {
                float frac = Math.max(0.10f, val / (float) maxVal);
                float fillH = chartH * frac;
                rect.set(left, topSpace + chartH - fillH, right, topSpace + chartH);
                canvas.drawRoundRect(rect, radius, radius, i == 6 ? barTodayPaint : barFillPaint);
                canvas.drawText(val + "m", cx, topSpace + chartH - fillH - 6f * d, valuePaint);
            }

            // Day label
            canvas.drawText(labels.get(i), cx, h - 6f * d, labelPaint);
        }
    }
}
