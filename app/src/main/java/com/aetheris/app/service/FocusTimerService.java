package com.aetheris.app.service;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.aetheris.app.data.AetherisStore;
import com.aetheris.app.util.FormatUtil;
import com.aetheris.app.util.NotificationHelper;

public class FocusTimerService extends Service {
    public static final String ACTION_START = "com.aetheris.app.focus.START";
    public static final String ACTION_PAUSE = "com.aetheris.app.focus.PAUSE";
    public static final String ACTION_RESET = "com.aetheris.app.focus.RESET";
    public static final String ACTION_SWITCH_PHASE = "com.aetheris.app.focus.SWITCH_PHASE";
    public static final String ACTION_BROADCAST_TICK = "com.aetheris.app.focus.TICK";

    public static final String EXTRA_PHASE = "phase"; // focus, short, long
    public static final String EXTRA_INTENTION = "intention";
    public static final String EXTRA_RUNNING = "running";
    public static final String EXTRA_REMAINING_MS = "remaining_ms";
    public static final String EXTRA_TOTAL_MS = "total_ms";

    // Static observable state for smooth zero-lag UI binding
    public static volatile boolean isRunning = false;
    public static volatile String currentPhase = "focus";
    public static volatile long totalDurationMs = 25 * 60_000L;
    public static volatile long remainingMs = 25 * 60_000L;
    public static volatile String currentIntention = "";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private long endTimeMs = 0L;

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (!isRunning) return;
            long rem = endTimeMs - System.currentTimeMillis();
            if (rem <= 0) {
                onPhaseComplete();
                return;
            }
            remainingMs = rem;
            updateOngoingNotification();
            broadcastState();
            handler.postDelayed(this, 500);
        }
    };

    public static void startOrResume(Context context, String phase, String intention) {
        Intent i = new Intent(context, FocusTimerService.class);
        i.setAction(ACTION_START);
        i.putExtra(EXTRA_PHASE, phase);
        i.putExtra(EXTRA_INTENTION, intention == null ? "" : intention);
        ContextCompat.startForegroundService(context, i);
    }

    public static void pause(Context context) {
        Intent i = new Intent(context, FocusTimerService.class);
        i.setAction(ACTION_PAUSE);
        context.startService(i);
    }

    public static void reset(Context context, String phase) {
        Intent i = new Intent(context, FocusTimerService.class);
        i.setAction(ACTION_RESET);
        i.putExtra(EXTRA_PHASE, phase);
        context.startService(i);
    }

    public static void switchPhase(Context context, String phase) {
        Intent i = new Intent(context, FocusTimerService.class);
        i.setAction(ACTION_SWITCH_PHASE);
        i.putExtra(EXTRA_PHASE, phase);
        context.startService(i);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || intent.getAction() == null) return START_NOT_STICKY;
        AetherisStore store = AetherisStore.get(this);
        String action = intent.getAction();

        switch (action) {
            case ACTION_START: {
                String phase = intent.getStringExtra(EXTRA_PHASE);
                String intention = intent.getStringExtra(EXTRA_INTENTION);
                if (phase != null && !phase.equals(currentPhase)) {
                    currentPhase = phase;
                    totalDurationMs = durationForPhase(store, phase);
                    remainingMs = totalDurationMs;
                } else if (remainingMs <= 1000 || remainingMs > totalDurationMs) {
                    totalDurationMs = durationForPhase(store, currentPhase);
                    remainingMs = totalDurationMs;
                }
                currentIntention = intention == null ? "" : intention;
                endTimeMs = System.currentTimeMillis() + remainingMs;
                isRunning = true;
                store.setFocusRuntimeState(true, currentPhase, endTimeMs, currentIntention);

                startForeground(NotificationHelper.NOTIF_FOCUS_ONGOING,
                        NotificationHelper.buildOngoingFocusNotification(this,
                                titleForPhase(currentPhase),
                                FormatUtil.formatCountdown(remainingMs) + " remaining"));
                handler.removeCallbacks(ticker);
                handler.post(ticker);
                broadcastState();
                break;
            }
            case ACTION_PAUSE: {
                if (isRunning) {
                    remainingMs = Math.max(0, endTimeMs - System.currentTimeMillis());
                }
                isRunning = false;
                handler.removeCallbacks(ticker);
                store.setFocusRuntimeState(false, currentPhase, 0L, currentIntention);
                stopForeground(STOP_FOREGROUND_REMOVE);
                broadcastState();
                stopSelf();
                break;
            }
            case ACTION_RESET:
            case ACTION_SWITCH_PHASE: {
                String phase = intent.getStringExtra(EXTRA_PHASE);
                if (phase != null) currentPhase = phase;
                isRunning = false;
                handler.removeCallbacks(ticker);
                totalDurationMs = durationForPhase(store, currentPhase);
                remainingMs = totalDurationMs;
                store.setFocusRuntimeState(false, currentPhase, 0L, currentIntention);
                stopForeground(STOP_FOREGROUND_REMOVE);
                broadcastState();
                stopSelf();
                break;
            }
        }
        return START_NOT_STICKY;
    }

    private void onPhaseComplete() {
        AetherisStore store = AetherisStore.get(this);
        String finishedPhase = currentPhase;
        int completedMins = Math.max(1, (int) (totalDurationMs / 60_000L));
        isRunning = false;
        handler.removeCallbacks(ticker);

        if ("focus".equals(finishedPhase)) {
            store.recordFocusSession(completedMins);
            NotificationHelper.maybeShowMilestoneNotification(this);
            currentPhase = "short";
        } else {
            currentPhase = "focus";
        }

        totalDurationMs = durationForPhase(store, currentPhase);
        remainingMs = totalDurationMs;
        store.setFocusRuntimeState(false, currentPhase, 0L, currentIntention);

        NotificationHelper.showFocusCompleteNotification(this, finishedPhase, completedMins);
        stopForeground(STOP_FOREGROUND_REMOVE);
        broadcastState();
        stopSelf();
    }

    private void updateOngoingNotification() {
        android.app.NotificationManager nm = getSystemService(android.app.NotificationManager.class);
        if (nm != null) {
            String sub = FormatUtil.formatCountdown(remainingMs)
                    + (currentIntention.isEmpty() ? " remaining" : " · " + currentIntention);
            nm.notify(NotificationHelper.NOTIF_FOCUS_ONGOING,
                    NotificationHelper.buildOngoingFocusNotification(this, titleForPhase(currentPhase), sub));
        }
    }

    private void broadcastState() {
        Intent b = new Intent(ACTION_BROADCAST_TICK);
        b.setPackage(getPackageName());
        b.putExtra(EXTRA_RUNNING, isRunning);
        b.putExtra(EXTRA_PHASE, currentPhase);
        b.putExtra(EXTRA_REMAINING_MS, remainingMs);
        b.putExtra(EXTRA_TOTAL_MS, totalDurationMs);
        sendBroadcast(b);
    }

    public static long durationForPhase(AetherisStore store, String phase) {
        if ("short".equals(phase)) return store.getShortBreakMins() * 60_000L;
        if ("long".equals(phase)) return store.getLongBreakMins() * 60_000L;
        return store.getFocusDurationMins() * 60_000L;
    }

    private String titleForPhase(String phase) {
        if ("short".equals(phase)) return "Aetheris · Short Break";
        if ("long".equals(phase)) return "Aetheris · Long Break";
        return "Aetheris · Focus Block";
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(ticker);
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
