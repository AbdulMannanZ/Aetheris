package com.aetheris.app.service;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.view.accessibility.AccessibilityEvent;

import com.aetheris.app.data.AetherisStore;
import com.aetheris.app.model.GuardedApp;
import com.aetheris.app.ui.guard.BlockOverlayActivity;
import com.aetheris.app.util.UsageTracker;

public class GuardAccessibilityService extends AccessibilityService {
    private String lastBlockedPkg = "";
    private long lastBlockedAtMs = 0L;

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null || event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            return;
        }
        CharSequence pkgSeq = event.getPackageName();
        if (pkgSeq == null) return;
        String pkg = pkgSeq.toString();

        // Never block ourselves, system UI, settings, or keyboards
        if (pkg.equals(getPackageName())
                || pkg.equals("com.android.systemui")
                || pkg.equals("com.android.settings")
                || pkg.contains("inputmethod")
                || pkg.contains("launcher")) {
            return;
        }

        AetherisStore store = AetherisStore.get(this);
        if (!store.isShieldEnabled()) return;

        GuardedApp app = store.getGuardedApp(pkg);
        if (app == null || !app.enabled) return;

        // If user currently holds an active timed pass, let them through cleanly
        if (store.hasActivePass(pkg)) return;

        boolean strictFocus = store.isStrictFocusBlockingNow();
        int usedMinutes = UsageTracker.getTodayUsageMinutesFor(this, pkg);
        boolean thresholdReached = app.thresholdMinutes > 0 && usedMinutes >= app.thresholdMinutes;

        if (!strictFocus && !thresholdReached) return;

        long now = System.currentTimeMillis();
        if (pkg.equals(lastBlockedPkg) && (now - lastBlockedAtMs) < 1800) {
            return;
        }
        lastBlockedPkg = pkg;
        lastBlockedAtMs = now;

        store.recordIntercept(pkg);

        Intent overlay = new Intent(this, BlockOverlayActivity.class);
        overlay.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        overlay.putExtra(BlockOverlayActivity.EXTRA_PACKAGE_NAME, app.packageName);
        overlay.putExtra(BlockOverlayActivity.EXTRA_APP_LABEL, app.label);
        overlay.putExtra(BlockOverlayActivity.EXTRA_THRESHOLD_MINS, app.thresholdMinutes);
        overlay.putExtra(BlockOverlayActivity.EXTRA_USED_MINS, usedMinutes);
        overlay.putExtra(BlockOverlayActivity.EXTRA_FOCUS_LOCK, strictFocus);
        startActivity(overlay);
    }

    @Override
    public void onInterrupt() {
    }
}
