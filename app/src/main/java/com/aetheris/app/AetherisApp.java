package com.aetheris.app;

import android.app.Application;

import com.aetheris.app.data.AetherisStore;
import com.aetheris.app.util.NotificationHelper;

public class AetherisApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        AetherisStore.init(this);
        NotificationHelper.createChannels(this);
        NotificationHelper.scheduleRecurringNotifications(this);
    }
}
