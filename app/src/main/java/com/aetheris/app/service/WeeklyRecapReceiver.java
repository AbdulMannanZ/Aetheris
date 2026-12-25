package com.aetheris.app.service;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import com.aetheris.app.util.NotificationHelper;

public class WeeklyRecapReceiver extends BroadcastReceiver {
    public static final String ACTION_WEEKLY_RECAP = "com.aetheris.app.ACTION_WEEKLY_RECAP";
    public static final String ACTION_EVENING_CHECKIN = "com.aetheris.app.ACTION_EVENING_CHECKIN";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getAction() == null) return;
        String action = intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action)) {
            NotificationHelper.scheduleRecurringNotifications(context);
        } else if (ACTION_WEEKLY_RECAP.equals(action)) {
            NotificationHelper.showWeeklyRecapNotification(context);
        } else if (ACTION_EVENING_CHECKIN.equals(action)) {
            NotificationHelper.showEveningCheckInNotification(context);
        }
    }
}
