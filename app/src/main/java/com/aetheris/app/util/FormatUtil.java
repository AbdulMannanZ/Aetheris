package com.aetheris.app.util;

import java.util.Locale;

public final class FormatUtil {
    private FormatUtil() {}

    public static String formatMinutesLong(int totalMinutes) {
        if (totalMinutes < 0) totalMinutes = 0;
        int hours = totalMinutes / 60;
        int mins = totalMinutes % 60;
        if (hours == 0) return mins + " min";
        if (mins == 0) return hours + (hours == 1 ? " hr" : " hrs");
        return hours + "h " + mins + "m";
    }

    public static String formatMinutesCompact(int totalMinutes) {
        if (totalMinutes < 0) totalMinutes = 0;
        int hours = totalMinutes / 60;
        int mins = totalMinutes % 60;
        if (hours == 0) return mins + "m";
        if (mins == 0) return hours + "h";
        return hours + "h " + mins + "m";
    }

    public static String formatCountdown(long remainingMillis) {
        if (remainingMillis < 0) remainingMillis = 0;
        long totalSeconds = (remainingMillis + 999) / 1000;
        long mins = totalSeconds / 60;
        long secs = totalSeconds % 60;
        return String.format(Locale.US, "%02d:%02d", mins, secs);
    }

    public static String formatReadableDuration(int totalMinutes) {
        if (totalMinutes < 0) totalMinutes = 0;
        int hours = totalMinutes / 60;
        int mins = totalMinutes % 60;
        if (hours == 0) return mins + (mins == 1 ? " minute" : " minutes");
        if (mins == 0) return hours + (hours == 1 ? " hour" : " hours");
        return hours + (hours == 1 ? " hr " : " hrs ") + mins + " min";
    }
}
