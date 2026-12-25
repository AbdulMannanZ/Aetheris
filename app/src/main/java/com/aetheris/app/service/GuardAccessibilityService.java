package com.aetheris.app.service;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.view.accessibility.AccessibilityEvent;

import com.aetheris.app.data.AetherisStore;
import com.aetheris.app.model.AppGroup;
import com.aetheris.app.ui.guard.BlockOverlayActivity;
import com.aetheris.app.util.UsageTracker;

import java.util.Map;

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

        if (pkg.equals(getPackageName())
                || pkg.equals("com.android.systemui")
                || pkg.equals("com.android.settings")
                || pkg.contains("inputmethod")
                || pkg.contains("launcher")) {
            return;
        }

        AetherisStore store = AetherisStore.get(this);
        if (!store.isShieldEnabled()) return;

        AppGroup group = store.findGroupForPackage(pkg);
        if (group == null || !group.enabled) return;

        // Pass granted for either this specific app OR its entire group lets it open
        if (store.hasActivePassForPackage(pkg)) return;

        boolean strictFocus = store.isStrictFocusBlockingNow();
        Map<String, Integer> usageMap = UsageTracker.getTodayUsageMinutesMap(this);
        int groupUsedMins = UsageTracker.getGroupUsageMinutes(group, usageMap);
        boolean thresholdReached = group.thresholdMinutes > 0 && groupUsedMins >= group.thresholdMinutes;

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
        overlay.putExtra(BlockOverlayActivity.EXTRA_PACKAGE_NAME, pkg);
        overlay.putExtra(BlockOverlayActivity.EXTRA_APP_LABEL, group.getLabelFor(pkg));
        overlay.putExtra(BlockOverlayActivity.EXTRA_GROUP_NAME, group.name);
        overlay.putExtra(BlockOverlayActivity.EXTRA_THRESHOLD_MINS, group.thresholdMinutes);
        overlay.putExtra(BlockOverlayActivity.EXTRA_USED_MINS, groupUsedMins);
        overlay.putExtra(BlockOverlayActivity.EXTRA_FOCUS_LOCK, strictFocus);
        startActivity(overlay);
    }

    @Override
    public void onInterrupt() {
    }
}
