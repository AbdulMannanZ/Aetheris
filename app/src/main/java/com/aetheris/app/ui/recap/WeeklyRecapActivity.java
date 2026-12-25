package com.aetheris.app.ui.recap;

import android.os.Bundle;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.aetheris.app.R;
import com.aetheris.app.data.AetherisStore;
import com.aetheris.app.model.DayStats;
import com.aetheris.app.ui.views.WeeklyBarChartView;
import com.aetheris.app.util.FormatUtil;
import com.aetheris.app.util.NotificationHelper;
import com.aetheris.app.util.PermissionHelper;

import java.util.List;

public class WeeklyRecapActivity extends AppCompatActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_weekly_recap);

        findViewById(R.id.btnBackRecap).setOnClickListener(v -> finish());

        AetherisStore store = AetherisStore.get(this);
        List<DayStats> week = store.getLast7DaysStats();

        int holds = 0, passes = 0, passMins = 0, focus = 0, reclaimed = 0;
        for (DayStats d : week) {
            holds += d.holdsKept;
            passes += d.passesGranted;
            passMins += d.passMinutes;
            focus += d.focusSessions;
            reclaimed += d.reclaimedMinutes;
        }
        int totalDecisions = holds + passes;
        int holdRate = totalDecisions > 0 ? Math.round((holds * 100f) / totalDecisions) : 100;
        int streak = store.getCurrentStreakDays();

        ((TextView) findViewById(R.id.tvRecapReclaimed)).setText(FormatUtil.formatMinutesLong(reclaimed));
        ((TextView) findViewById(R.id.tvRecapHoldRate)).setText(
                holdRate + "% hold rate · " + streak + (streak == 1 ? " day streak" : " days streak"));
        ((TextView) findViewById(R.id.tvRecapHolds)).setText(String.valueOf(holds));
        ((TextView) findViewById(R.id.tvRecapPasses)).setText(String.valueOf(passes));
        ((TextView) findViewById(R.id.tvRecapFocus)).setText(String.valueOf(focus));
        ((TextView) findViewById(R.id.tvRecapPassMins)).setText(FormatUtil.formatMinutesCompact(passMins));

        WeeklyBarChartView chart = findViewById(R.id.weeklyChart);
        chart.setData(week);

        TextView tvInsight = findViewById(R.id.tvRecapInsight);
        if (holds == 0 && focus == 0) {
            tvInsight.setText("Your calm streak starts with just one choice — try a 25-minute focus block or your first hold today.");
        } else if (holdRate >= 75) {
            tvInsight.setText("Strong week, " + store.getProfile().getFirstName()
                    + ". You kept " + holdRate + "% of your holds — you're choosing real breaks over mindless loops.");
        } else {
            tvInsight.setText("Steady progress. Next time boredom strikes, try stepping outside for two minutes before asking for a pass.");
        }

        findViewById(R.id.btnSendTestRecapNotif).setOnClickListener(v -> {
            if (!PermissionHelper.hasNotificationPermission(this)) {
                Toast.makeText(this, "Enable notifications in Apps & Settings first", Toast.LENGTH_SHORT).show();
                return;
            }
            NotificationHelper.showWeeklyRecapNotification(this);
            Toast.makeText(this, "Weekly recap notification sent", Toast.LENGTH_SHORT).show();
        });
    }
}
