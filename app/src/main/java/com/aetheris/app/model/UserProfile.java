package com.aetheris.app.model;

import java.util.ArrayList;
import java.util.List;

public class UserProfile {
    public String name = "";
    public List<String> goals = new ArrayList<>();
    public int dailyScreenTimeMinutes = 270; // 4h 30m default
    public boolean screenTimeUnsure = false;
    public boolean onboardingComplete = false;
    public boolean notificationsEnabled = false;

    public String getFirstName() {
        if (name == null || name.trim().isEmpty()) return "friend";
        String trimmed = name.trim();
        int space = trimmed.indexOf(' ');
        return space > 0 ? trimmed.substring(0, space) : trimmed;
    }
}
