package com.aetheris.app.model;

public class GuardedApp {
    public String packageName;
    public String label;
    public int thresholdMinutes;
    public boolean enabled;

    public GuardedApp() {
    }

    public GuardedApp(String packageName, String label, int thresholdMinutes, boolean enabled) {
        this.packageName = packageName;
        this.label = label;
        this.thresholdMinutes = thresholdMinutes;
        this.enabled = enabled;
    }
}
