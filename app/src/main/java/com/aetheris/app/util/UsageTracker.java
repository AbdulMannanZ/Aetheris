package com.aetheris.app.util;

import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;

import androidx.core.content.ContextCompat;

import com.aetheris.app.R;
import com.aetheris.app.model.AppGroup;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class UsageTracker {
    public interface AppsCallback {
        void onLoaded(List<InstalledApp> apps);
    }

    public static class InstalledApp {
        public final String packageName;
        public final String label;
        public InstalledApp(String packageName, String label) {
            this.packageName = packageName;
            this.label = label;
        }
    }

    private static final ExecutorService APP_LOADER = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile List<InstalledApp> cachedApps = null;
    private static final Map<String, Drawable> ICON_CACHE = new ConcurrentHashMap<>();

    private UsageTracker() {}

    public static Map<String, Integer> getTodayUsageMinutesMap(Context context) {
        Map<String, Integer> minutesMap = new HashMap<>();
        if (!PermissionHelper.hasUsageAccess(context)) return minutesMap;

        try {
            UsageStatsManager usm = (UsageStatsManager) context.getSystemService(Context.USAGE_STATS_SERVICE);
            if (usm == null) return minutesMap;

            Calendar cal = Calendar.getInstance();
            cal.set(Calendar.HOUR_OF_DAY, 0);
            cal.set(Calendar.MINUTE, 0);
            cal.set(Calendar.SECOND, 0);
            cal.set(Calendar.MILLISECOND, 0);
            long start = cal.getTimeInMillis();
            long end = System.currentTimeMillis();

            UsageEvents events = usm.queryEvents(start, end);
            if (events == null) return minutesMap;

            Map<String, Long> activeStart = new HashMap<>();
            Map<String, Long> totalMillis = new HashMap<>();
            UsageEvents.Event event = new UsageEvents.Event();

            while (events.hasNextEvent()) {
                events.getNextEvent(event);
                String pkg = event.getPackageName();
                if (pkg == null) continue;
                int type = event.getEventType();
                if (type == UsageEvents.Event.ACTIVITY_RESUMED) {
                    activeStart.put(pkg, event.getTimeStamp());
                } else if (type == UsageEvents.Event.ACTIVITY_PAUSED
                        || type == UsageEvents.Event.ACTIVITY_STOPPED) {
                    Long resumedAt = activeStart.remove(pkg);
                    if (resumedAt != null && event.getTimeStamp() > resumedAt) {
                        long delta = event.getTimeStamp() - resumedAt;
                        if (delta < 6 * 3600_000L) {
                            totalMillis.put(pkg, totalMillis.getOrDefault(pkg, 0L) + delta);
                        }
                    }
                }
            }

            for (Map.Entry<String, Long> entry : activeStart.entrySet()) {
                long delta = end - entry.getValue();
                if (delta > 0 && delta < 3 * 3600_000L) {
                    totalMillis.put(entry.getKey(), totalMillis.getOrDefault(entry.getKey(), 0L) + delta);
                }
            }

            for (Map.Entry<String, Long> entry : totalMillis.entrySet()) {
                int mins = (int) (entry.getValue() / 60_000L);
                if (mins > 0) minutesMap.put(entry.getKey(), mins);
            }
        } catch (Exception ignored) {
        }
        return minutesMap;
    }

    public static int getGroupUsageMinutes(AppGroup group, Map<String, Integer> usageMap) {
        if (group == null || group.packageNames == null || usageMap == null) return 0;
        int total = 0;
        for (String pkg : group.packageNames) {
            Integer m = usageMap.get(pkg);
            if (m != null) total += m;
        }
        return total;
    }

    public static int getTodayUsageMinutesFor(Context context, String packageName) {
        Integer m = getTodayUsageMinutesMap(context).get(packageName);
        return m != null ? m : 0;
    }

    /** Pre-warms app list + icons off the main thread so tab switching is completely instant. */
    public static void preloadAppsAsync(Context context) {
        if (cachedApps != null) return;
        final Context appCtx = context.getApplicationContext();
        APP_LOADER.execute(() -> {
            List<InstalledApp> list = queryLaunchableApps(appCtx);
            cachedApps = list;
        });
    }

    public static void loadLaunchableAppsAsync(Context context, AppsCallback callback) {
        List<InstalledApp> existing = cachedApps;
        if (existing != null) {
            callback.onLoaded(existing);
            return;
        }
        final Context appCtx = context.getApplicationContext();
        APP_LOADER.execute(() -> {
            List<InstalledApp> list = queryLaunchableApps(appCtx);
            cachedApps = list;
            MAIN.post(() -> callback.onLoaded(list));
        });
    }

    public static List<InstalledApp> getLaunchableApps(Context context) {
        if (cachedApps != null) return cachedApps;
        List<InstalledApp> list = queryLaunchableApps(context.getApplicationContext());
        cachedApps = list;
        return list;
    }

    private static List<InstalledApp> queryLaunchableApps(Context context) {
        List<InstalledApp> result = new ArrayList<>();
        try {
            PackageManager pm = context.getPackageManager();
            Intent intent = new Intent(Intent.ACTION_MAIN, null);
            intent.addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> resolveInfos = pm.queryIntentActivities(intent, 0);
            Set<String> seen = new HashSet<>();
            String selfPkg = context.getPackageName();

            for (ResolveInfo ri : resolveInfos) {
                if (ri.activityInfo == null) continue;
                String pkg = ri.activityInfo.packageName;
                if (pkg == null || pkg.equals(selfPkg) || seen.contains(pkg)) continue;
                seen.add(pkg);
                CharSequence labelSeq = ri.loadLabel(pm);
                String label = labelSeq != null ? labelSeq.toString().trim() : pkg;
                if (label.isEmpty()) label = pkg;
                result.add(new InstalledApp(pkg, label));
                if (!ICON_CACHE.containsKey(pkg)) {
                    try {
                        ICON_CACHE.put(pkg, ri.loadIcon(pm));
                    } catch (Exception ignored) {
                    }
                }
            }
            Collections.sort(result, (a, b) -> {
                boolean aPop = isCommonDistraction(a.packageName);
                boolean bPop = isCommonDistraction(b.packageName);
                if (aPop != bPop) return aPop ? -1 : 1;
                return a.label.compareToIgnoreCase(b.label);
            });
        } catch (Exception ignored) {
        }
        return result;
    }

    public static boolean isCommonDistraction(String pkg) {
        if (pkg == null) return false;
        String p = pkg.toLowerCase();
        return p.contains("instagram")
                || p.contains("youtube")
                || p.contains("tiktok")
                || p.contains("musically")
                || p.contains("twitter")
                || p.contains("reddit")
                || p.contains("facebook")
                || p.contains("snapchat")
                || p.contains("chrome")
                || p.contains("netflix")
                || p.contains("twitch")
                || p.contains("pinterest")
                || p.contains("browser")
                || p.contains("whatsapp")
                || p.contains("telegram")
                || p.contains("discord");
    }

    public static Drawable loadAppIcon(Context context, String packageName) {
        if (packageName == null) {
            return ContextCompat.getDrawable(context, R.drawable.ic_aetheris_logo);
        }
        Drawable cached = ICON_CACHE.get(packageName);
        if (cached != null) return cached;
        try {
            PackageManager pm = context.getPackageManager();
            ApplicationInfo info = pm.getApplicationInfo(packageName, 0);
            Drawable d = pm.getApplicationIcon(info);
            ICON_CACHE.put(packageName, d);
            return d;
        } catch (Exception e) {
            return ContextCompat.getDrawable(context, R.drawable.ic_aetheris_logo);
        }
    }

    public static boolean launchApp(Context context, String packageName) {
        try {
            Intent launch = context.getPackageManager().getLaunchIntentForPackage(packageName);
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(launch);
                return true;
            }
        } catch (Exception ignored) {
        }
        return false;
    }
}
