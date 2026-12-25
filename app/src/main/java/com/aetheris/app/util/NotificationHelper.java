package com.aetheris.app.util;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import androidx.core.app.NotificationCompat;

import com.aetheris.app.R;
import com.aetheris.app.data.AetherisStore;
import com.aetheris.app.model.DayStats;
import com.aetheris.app.service.WeeklyRecapReceiver;
import com.aetheris.app.ui.main.MainActivity;
import com.aetheris.app.ui.recap.WeeklyRecapActivity;

import java.util.Calendar;
import java.util.List;

public final class NotificationHelper {
    public static final String CHANNEL_FOCUS = "aetheris_focus";
    public static final String CHANNEL_RECAP = "aetheris_recap";
    public static final String CHANNEL_MILESTONE = "aetheris_milestone";

    public static final int NOTIF_FOCUS_ONGOING = 1001;
    public static final int NOTIF_FOCUS_DONE = 1002;
    public static final int NOTIF_WEEKLY_RECAP = 1003;
    public static final int NOTIF_MILESTONE = 1004;
    public static final int NOTIF_CHECKIN = 1005;

    private NotificationHelper() {}

    public static void createChannels(Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        if (nm == null) return;

        NotificationChannel focus = new NotificationChannel(
                CHANNEL_FOCUS,
                context.getString(R.string.channel_focus_name),
                NotificationManager.IMPORTANCE_LOW);
        focus.setDescription(context.getString(R.string.channel_focus_desc));
        focus.setShowBadge(false);

        NotificationChannel recap = new NotificationChannel(
                CHANNEL_RECAP,
                context.getString(R.string.channel_recap_name),
                NotificationManager.IMPORTANCE_DEFAULT);
        recap.setDescription(context.getString(R.string.channel_recap_desc));

        NotificationChannel milestone = new NotificationChannel(
                CHANNEL_MILESTONE,
                context.getString(R.string.channel_milestone_name),
                NotificationManager.IMPORTANCE_DEFAULT);
        milestone.setDescription(context.getString(R.string.channel_milestone_desc));

        nm.createNotificationChannel(focus);
        nm.createNotificationChannel(recap);
        nm.createNotificationChannel(milestone);
    }

    public static Notification buildOngoingFocusNotification(Context context, String title, String content) {
        Intent open = new Intent(context, MainActivity.class);
        open.putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_FOCUS);
        open.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(context, 10, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        return new NotificationCompat.Builder(context, CHANNEL_FOCUS)
                .setSmallIcon(R.drawable.ic_stat_aetheris)
                .setContentTitle(title)
                .setContentText(content)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(pi)
                .setColor(context.getColor(R.color.aetheris_teal))
                .build();
    }

    public static void showFocusCompleteNotification(Context context, String phase, int minutesCompleted) {
        if (!PermissionHelper.hasNotificationPermission(context)) return;
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        if (nm == null) return;

        String title;
        String body;
        if ("focus".equals(phase)) {
            title = "Focus block complete";
            body = "You held steady for " + minutesCompleted + " min. Step away from the screen for a real break.";
        } else {
            title = "Break complete";
            body = "Feeling refreshed? Ready to settle back into your next focus block.";
        }

        Intent open = new Intent(context, MainActivity.class);
        open.putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_FOCUS);
        open.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(context, 11, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification n = new NotificationCompat.Builder(context, CHANNEL_MILESTONE)
                .setSmallIcon(R.drawable.ic_stat_aetheris)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(body))
                .setAutoCancel(true)
                .setContentIntent(pi)
                .setColor(context.getColor(R.color.aetheris_coral))
                .build();
        nm.notify(NOTIF_FOCUS_DONE, n);
    }

    public static void showWeeklyRecapNotification(Context context) {
        if (!PermissionHelper.hasNotificationPermission(context)) return;
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        if (nm == null) return;

        AetherisStore store = AetherisStore.get(context);
        List<DayStats> week = store.getLast7DaysStats();
        int holds = 0, passes = 0, focus = 0, reclaimed = 0;
        for (DayStats d : week) {
            holds += d.holdsKept;
            passes += d.passesGranted;
            focus += d.focusSessions;
            reclaimed += d.reclaimedMinutes;
        }
        String firstName = store.getProfile().getFirstName();
        String title = "Your Aetheris weekly recap";
        String summary = "Hey " + firstName + " — you kept " + holds + " holds, took " + passes
                + " passes, finished " + focus + " focus blocks, and reclaimed "
                + FormatUtil.formatMinutesLong(reclaimed) + ".";

        Intent open = new Intent(context, WeeklyRecapActivity.class);
        PendingIntent pi = PendingIntent.getActivity(context, 12, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification n = new NotificationCompat.Builder(context, CHANNEL_RECAP)
                .setSmallIcon(R.drawable.ic_stat_aetheris)
                .setContentTitle(title)
                .setContentText("Reclaimed " + FormatUtil.formatMinutesLong(reclaimed) + " this week")
                .setStyle(new NotificationCompat.BigTextStyle().bigText(summary))
                .setAutoCancel(true)
                .setContentIntent(pi)
                .setColor(context.getColor(R.color.aetheris_teal))
                .build();
        nm.notify(NOTIF_WEEKLY_RECAP, n);
    }

    public static void maybeShowMilestoneNotification(Context context) {
        AetherisStore store = AetherisStore.get(context);
        int totalHolds = store.getTotalHoldsAllTime();
        int last = store.getLastMilestoneShown();
        int[] milestones = {1, 5, 10, 25, 50, 100};
        int hit = 0;
        for (int m : milestones) {
            if (totalHolds >= m && m > last) hit = m;
        }
        if (hit == 0) return;
        store.setLastMilestoneShown(hit);

        if (!PermissionHelper.hasNotificationPermission(context)) return;
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        if (nm == null) return;

        String msg = hit == 1
                ? "Your first hold kept! Choosing the real world once makes the next time easier."
                : "You've chosen yourself " + hit + " times over mindless scrolling. Keep making room for what matters.";

        Intent open = new Intent(context, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(context, 13, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification n = new NotificationCompat.Builder(context, CHANNEL_MILESTONE)
                .setSmallIcon(R.drawable.ic_stat_aetheris)
                .setContentTitle("Milestone: " + hit + (hit == 1 ? " hold kept" : " holds kept"))
                .setContentText(msg)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(msg))
                .setAutoCancel(true)
                .setContentIntent(pi)
                .setColor(context.getColor(R.color.aetheris_sand))
                .build();
        nm.notify(NOTIF_MILESTONE, n);
    }

    public static void showEveningCheckInNotification(Context context) {
        if (!PermissionHelper.hasNotificationPermission(context)) return;
        NotificationManager nm = context.getSystemService(NotificationManager.class);
        if (nm == null) return;

        AetherisStore store = AetherisStore.get(context);
        DayStats today = store.getTodayStats();
        String msg = today.holdsKept > 0
                ? "Nice calm day — " + today.holdsKept + " holds kept today. Wind down screen-free tonight."
                : "Evening check-in: how's your focus feeling today? A quiet hour before bed helps sleep.";

        Intent open = new Intent(context, MainActivity.class);
        open.putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_COMPANION);
        PendingIntent pi = PendingIntent.getActivity(context, 14, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification n = new NotificationCompat.Builder(context, CHANNEL_MILESTONE)
                .setSmallIcon(R.drawable.ic_stat_aetheris)
                .setContentTitle("Evening check-in")
                .setContentText(msg)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(msg))
                .setAutoCancel(true)
                .setContentIntent(pi)
                .setColor(context.getColor(R.color.aetheris_teal))
                .build();
        nm.notify(NOTIF_CHECKIN, n);
    }

    public static void scheduleRecurringNotifications(Context context) {
        try {
            AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;

            // Weekly recap: Sunday 7:00 PM
            Intent recapIntent = new Intent(context, WeeklyRecapReceiver.class);
            recapIntent.setAction(WeeklyRecapReceiver.ACTION_WEEKLY_RECAP);
            PendingIntent recapPi = PendingIntent.getBroadcast(context, 201, recapIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

            Calendar recapCal = Calendar.getInstance();
            recapCal.set(Calendar.DAY_OF_WEEK, Calendar.SUNDAY);
            recapCal.set(Calendar.HOUR_OF_DAY, 19);
            recapCal.set(Calendar.MINUTE, 0);
            recapCal.set(Calendar.SECOND, 0);
            if (recapCal.getTimeInMillis() <= System.currentTimeMillis()) {
                recapCal.add(Calendar.DAY_OF_YEAR, 7);
            }
            am.setInexactRepeating(AlarmManager.RTC_WAKEUP, recapCal.getTimeInMillis(),
                    AlarmManager.INTERVAL_DAY * 7, recapPi);

            // Evening gentle check-in: daily 9:00 PM
            Intent checkInIntent = new Intent(context, WeeklyRecapReceiver.class);
            checkInIntent.setAction(WeeklyRecapReceiver.ACTION_EVENING_CHECKIN);
            PendingIntent checkInPi = PendingIntent.getBroadcast(context, 202, checkInIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

            Calendar eveningCal = Calendar.getInstance();
            eveningCal.set(Calendar.HOUR_OF_DAY, 21);
            eveningCal.set(Calendar.MINUTE, 0);
            eveningCal.set(Calendar.SECOND, 0);
            if (eveningCal.getTimeInMillis() <= System.currentTimeMillis()) {
                eveningCal.add(Calendar.DAY_OF_YEAR, 1);
            }
            am.setInexactRepeating(AlarmManager.RTC_WAKEUP, eveningCal.getTimeInMillis(),
                    AlarmManager.INTERVAL_DAY, checkInPi);
        } catch (Exception ignored) {
        }
    }
}
