package com.aetheris.app.model;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A user-named group of apps (e.g. "Social Media", "Games", "Browsers", "Study")
 * sharing one daily time threshold and optional timed passes.
 */
public class AppGroup {
    public String id;
    public String name;
    public int thresholdMinutes;
    public boolean enabled = true;
    public List<String> packageNames = new ArrayList<>();
    public Map<String, String> appLabels = new HashMap<>();

    public AppGroup() {
        this.id = UUID.randomUUID().toString();
    }

    public AppGroup(String name, int thresholdMinutes) {
        this.id = UUID.randomUUID().toString();
        this.name = name;
        this.thresholdMinutes = thresholdMinutes;
        this.enabled = true;
    }

    public boolean containsPackage(String pkg) {
        return pkg != null && packageNames != null && packageNames.contains(pkg);
    }

    public String getLabelFor(String pkg) {
        if (appLabels != null && appLabels.containsKey(pkg)) {
            return appLabels.get(pkg);
        }
        return pkg;
    }

    public void addApp(String pkg, String label) {
        if (packageNames == null) packageNames = new ArrayList<>();
        if (appLabels == null) appLabels = new HashMap<>();
        if (!packageNames.contains(pkg)) {
            packageNames.add(pkg);
        }
        appLabels.put(pkg, (label == null || label.isEmpty()) ? pkg : label);
    }
}
