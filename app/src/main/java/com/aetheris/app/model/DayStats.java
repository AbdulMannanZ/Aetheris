package com.aetheris.app.model;

import java.util.HashMap;
import java.util.Map;

public class DayStats {
    public String dateKey; // yyyy-MM-dd
    public int holdsKept;
    public int passesGranted;
    public int passMinutes;
    public int focusSessions;
    public int focusMinutes;
    public int reclaimedMinutes;
    public Map<String, Integer> appIntercepts = new HashMap<>();

    public DayStats() {
    }

    public DayStats(String dateKey) {
        this.dateKey = dateKey;
    }
}
