package com.aetheris.app.data;

import android.content.Context;
import android.content.SharedPreferences;

import com.aetheris.app.model.AppGroup;
import com.aetheris.app.model.ChatMessage;
import com.aetheris.app.model.DayStats;
import com.aetheris.app.model.GuardedApp;
import com.aetheris.app.model.UserProfile;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class AetherisStore {
    public static final String STRICTNESS_GENTLE = "gentle";
    public static final String STRICTNESS_BALANCED = "balanced";
    public static final String STRICTNESS_FIRM = "firm";

    private static final String PREFS_NAME = "aetheris_prefs_v1";
    private static final String KEY_PROFILE = "profile";
    private static final String KEY_GUARDED = "guarded_apps";
    private static final String KEY_GROUPS = "app_groups_v2";
    private static final String KEY_STATS = "day_stats";
    private static final String KEY_PASSES = "active_passes";
    private static final String KEY_CHAT = "chat_messages";
    private static final String KEY_SHIELD = "shield_enabled";
    private static final String KEY_STRICT_FOCUS = "strict_focus_lock";
    private static final String KEY_STRICTNESS = "strictness_level";
    private static final String KEY_GEMINI_KEY = "gemini_api_key";
    private static final String KEY_GEMINI_MODEL = "gemini_model";
    private static final String KEY_GEMINI_VERIFIED = "gemini_verified";
    private static final String KEY_GEMINI_LAST_ERROR = "gemini_last_error";
    private static final String KEY_FOCUS_MINS = "pomodoro_focus_mins";
    private static final String KEY_SHORT_BREAK = "pomodoro_short_break";
    private static final String KEY_LONG_BREAK = "pomodoro_long_break";
    private static final String KEY_FOCUS_ACTIVE = "focus_session_active";
    private static final String KEY_FOCUS_PHASE = "focus_phase";
    private static final String KEY_FOCUS_END_MS = "focus_end_ms";
    private static final String KEY_FOCUS_INTENTION = "focus_intention";
    private static final String KEY_MILESTONE_LAST = "milestone_last_shown";
    private static final String KEY_PASS_HISTORY = "pass_history_v2";

    public static class PassHistoryRecord {
        public String dateKey = "";
        public int countToday = 0;
        public long lastGrantedAtMs = 0L;
        public String lastReasonNormalized = "";
    }

    private static AetherisStore instance;
    private final SharedPreferences prefs;
    private final Gson gson = new Gson();
    private final SimpleDateFormat dayFormat = new SimpleDateFormat("yyyy-MM-dd", Locale.US);

    private AetherisStore(Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        migrateLegacyGuardedAppsIfNeeded();
    }

    public static synchronized void init(Context context) {
        if (instance == null) {
            instance = new AetherisStore(context);
        }
    }

    public static synchronized AetherisStore get(Context context) {
        if (instance == null) {
            instance = new AetherisStore(context);
        }
        return instance;
    }

    /** Seamlessly migrates v1.0 individual guarded apps into a single starter AppGroup. */
    private void migrateLegacyGuardedAppsIfNeeded() {
        if (prefs.contains(KEY_GROUPS)) return;
        List<GuardedApp> legacy = getLegacyGuardedApps();
        if (legacy.isEmpty()) return;
        int avgLimit = 45;
        if (!legacy.isEmpty()) {
            avgLimit = Math.max(15, legacy.get(0).thresholdMinutes);
        }
        AppGroup migrated = new AppGroup("Daily Guarded", avgLimit);
        for (GuardedApp a : legacy) {
            migrated.addApp(a.packageName, a.label);
        }
        List<AppGroup> groups = new ArrayList<>();
        groups.add(migrated);
        saveAppGroups(groups);
    }

    // --- Profile ---
    public UserProfile getProfile() {
        String raw = prefs.getString(KEY_PROFILE, null);
        if (raw == null) return new UserProfile();
        try {
            UserProfile p = gson.fromJson(raw, UserProfile.class);
            return p != null ? p : new UserProfile();
        } catch (Exception e) {
            return new UserProfile();
        }
    }

    public void saveProfile(UserProfile profile) {
        prefs.edit().putString(KEY_PROFILE, gson.toJson(profile)).apply();
    }

    // --- Custom App Groups ---
    public List<AppGroup> getAppGroups() {
        String raw = prefs.getString(KEY_GROUPS, null);
        if (raw == null) return new ArrayList<>();
        try {
            Type type = new TypeToken<List<AppGroup>>() {}.getType();
            List<AppGroup> list = gson.fromJson(raw, type);
            return list != null ? list : new ArrayList<>();
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    public void saveAppGroups(List<AppGroup> groups) {
        prefs.edit().putString(KEY_GROUPS, gson.toJson(groups)).apply();
    }

    public void upsertAppGroup(AppGroup group) {
        List<AppGroup> groups = getAppGroups();
        boolean replaced = false;
        for (int i = 0; i < groups.size(); i++) {
            if (groups.get(i).id.equals(group.id)) {
                groups.set(i, group);
                replaced = true;
                break;
            }
        }
        if (!replaced) groups.add(group);
        saveAppGroups(groups);
    }

    public void deleteAppGroup(String groupId) {
        List<AppGroup> groups = getAppGroups();
        groups.removeIf(g -> g.id.equals(groupId));
        saveAppGroups(groups);
    }

    public AppGroup getGroupById(String groupId) {
        if (groupId == null) return null;
        for (AppGroup g : getAppGroups()) {
            if (groupId.equals(g.id)) return g;
        }
        return null;
    }

    public AppGroup findGroupForPackage(String packageName) {
        if (packageName == null) return null;
        for (AppGroup g : getAppGroups()) {
            if (g.enabled && g.containsPackage(packageName)) return g;
        }
        return null;
    }

    public List<GuardedApp> getFlattenedGuardedApps() {
        List<GuardedApp> out = new ArrayList<>();
        for (AppGroup g : getAppGroups()) {
            if (!g.enabled || g.packageNames == null) continue;
            for (String pkg : g.packageNames) {
                out.add(new GuardedApp(pkg, g.getLabelFor(pkg), g.thresholdMinutes, true));
            }
        }
        return out;
    }

    private List<GuardedApp> getLegacyGuardedApps() {
        String raw = prefs.getString(KEY_GUARDED, null);
        if (raw == null) return new ArrayList<>();
        try {
            Type type = new TypeToken<List<GuardedApp>>() {}.getType();
            List<GuardedApp> list = gson.fromJson(raw, type);
            return list != null ? list : new ArrayList<>();
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    // --- Active Passes (supports both individual package AND group passes via "group:<id>") ---
    public Map<String, Long> getActivePasses() {
        String raw = prefs.getString(KEY_PASSES, null);
        Map<String, Long> result = new HashMap<>();
        if (raw == null) return result;
        try {
            Type type = new TypeToken<Map<String, Long>>() {}.getType();
            Map<String, Long> loaded = gson.fromJson(raw, type);
            if (loaded != null) {
                long now = System.currentTimeMillis();
                for (Map.Entry<String, Long> entry : loaded.entrySet()) {
                    if (entry.getValue() != null && entry.getValue() > now) {
                        result.put(entry.getKey(), entry.getValue());
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return result;
    }

    public long getActivePassExpiry(String key) {
        Long expiry = getActivePasses().get(key);
        return expiry != null ? expiry : 0L;
    }

    public boolean hasActivePassForPackage(String packageName) {
        long now = System.currentTimeMillis();
        Map<String, Long> passes = getActivePasses();
        Long pkgExpiry = passes.get(packageName);
        if (pkgExpiry != null && pkgExpiry > now) return true;
        AppGroup group = findGroupForPackage(packageName);
        if (group != null) {
            Long gExpiry = passes.get("group:" + group.id);
            return gExpiry != null && gExpiry > now;
        }
        return false;
    }

    public long getPassExpiryForGroup(String groupId) {
        return getActivePassExpiry("group:" + groupId);
    }

    public long grantPass(String key, int minutes) {
        Map<String, Long> passes = getActivePasses();
        long expiry = System.currentTimeMillis() + (minutes * 60_000L);
        passes.put(key, expiry);
        prefs.edit().putString(KEY_PASSES, gson.toJson(passes)).apply();
        recordPass(minutes);
        return expiry;
    }

    public void revokePass(String key) {
        Map<String, Long> passes = getActivePasses();
        passes.remove(key);
        prefs.edit().putString(KEY_PASSES, gson.toJson(passes)).apply();
    }

    public Map.Entry<String, Long> getSoonestActivePass() {
        Map<String, Long> passes = getActivePasses();
        Map.Entry<String, Long> best = null;
        for (Map.Entry<String, Long> e : passes.entrySet()) {
            if (best == null || e.getValue() < best.getValue()) {
                best = e;
            }
        }
        return best;
    }

    public String getFriendlyPassName(String passKey) {
        if (passKey == null) return "App";
        if (passKey.startsWith("group:")) {
            AppGroup g = getGroupById(passKey.substring(6));
            return g != null ? g.name : "Group";
        }
        AppGroup g = findGroupForPackage(passKey);
        if (g != null) return g.getLabelFor(passKey);
        return passKey;
    }

    // --- Stats & Streaks ---
    public String todayKey() {
        return dayFormat.format(Calendar.getInstance().getTime());
    }

    private Map<String, DayStats> getAllStats() {
        String raw = prefs.getString(KEY_STATS, null);
        if (raw == null) return new HashMap<>();
        try {
            Type type = new TypeToken<Map<String, DayStats>>() {}.getType();
            Map<String, DayStats> loaded = gson.fromJson(raw, type);
            return loaded != null ? loaded : new HashMap<>();
        } catch (Exception e) {
            return new HashMap<>();
        }
    }

    private void saveAllStats(Map<String, DayStats> stats) {
        prefs.edit().putString(KEY_STATS, gson.toJson(stats)).apply();
    }

    public DayStats getTodayStats() {
        String key = todayKey();
        DayStats s = getAllStats().get(key);
        return s != null ? s : new DayStats(key);
    }

    public List<DayStats> getLast7DaysStats() {
        Map<String, DayStats> all = getAllStats();
        List<DayStats> week = new ArrayList<>();
        Calendar cal = Calendar.getInstance();
        cal.add(Calendar.DAY_OF_YEAR, -6);
        for (int i = 0; i < 7; i++) {
            String key = dayFormat.format(cal.getTime());
            DayStats s = all.get(key);
            week.add(s != null ? s : new DayStats(key));
            cal.add(Calendar.DAY_OF_YEAR, 1);
        }
        return week;
    }

    public void recordHold(String targetKey, int estimatedReclaimedMins) {
        Map<String, DayStats> all = getAllStats();
        String key = todayKey();
        DayStats today = all.containsKey(key) ? all.get(key) : new DayStats(key);
        today.holdsKept += 1;
        today.reclaimedMinutes += Math.max(5, estimatedReclaimedMins);
        if (targetKey != null && !targetKey.isEmpty()) {
            Integer prev = today.appIntercepts.get(targetKey);
            today.appIntercepts.put(targetKey, prev == null ? 1 : prev + 1);
        }
        all.put(key, today);
        saveAllStats(all);
    }

    public void recordIntercept(String targetKey) {
        Map<String, DayStats> all = getAllStats();
        String key = todayKey();
        DayStats today = all.containsKey(key) ? all.get(key) : new DayStats(key);
        if (targetKey != null && !targetKey.isEmpty()) {
            Integer prev = today.appIntercepts.get(targetKey);
            today.appIntercepts.put(targetKey, prev == null ? 1 : prev + 1);
        }
        all.put(key, today);
        saveAllStats(all);
    }

    public void recordPass(int minutes) {
        Map<String, DayStats> all = getAllStats();
        String key = todayKey();
        DayStats today = all.containsKey(key) ? all.get(key) : new DayStats(key);
        today.passesGranted += 1;
        today.passMinutes += Math.max(1, minutes);
        all.put(key, today);
        saveAllStats(all);
    }

    public void recordFocusSession(int minutes) {
        Map<String, DayStats> all = getAllStats();
        String key = todayKey();
        DayStats today = all.containsKey(key) ? all.get(key) : new DayStats(key);
        today.focusSessions += 1;
        today.focusMinutes += Math.max(1, minutes);
        today.reclaimedMinutes += Math.max(1, minutes);
        all.put(key, today);
        saveAllStats(all);
    }

    public int getCurrentStreakDays() {
        Map<String, DayStats> all = getAllStats();
        Calendar cal = Calendar.getInstance();
        int streak = 0;
        for (int i = 0; i < 365; i++) {
            String key = dayFormat.format(cal.getTime());
            DayStats s = all.get(key);
            boolean active = s != null && (s.holdsKept > 0 || s.focusSessions > 0);
            if (active) {
                streak++;
            } else if (i > 0) {
                break;
            }
            cal.add(Calendar.DAY_OF_YEAR, -1);
        }
        return streak;
    }

    public int getTotalHoldsAllTime() {
        int total = 0;
        for (DayStats s : getAllStats().values()) {
            total += s.holdsKept;
        }
        return total;
    }

    // --- Chat History ---
    public List<ChatMessage> getChatMessages() {
        String raw = prefs.getString(KEY_CHAT, null);
        if (raw == null) return new ArrayList<>();
        try {
            Type type = new TypeToken<List<ChatMessage>>() {}.getType();
            List<ChatMessage> list = gson.fromJson(raw, type);
            return list != null ? list : new ArrayList<>();
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    public void saveChatMessages(List<ChatMessage> messages) {
        List<ChatMessage> trimmed = messages;
        if (messages.size() > 60) {
            trimmed = new ArrayList<>(messages.subList(messages.size() - 60, messages.size()));
        }
        prefs.edit().putString(KEY_CHAT, gson.toJson(trimmed)).apply();
    }

    public void clearChatMessages() {
        prefs.edit().remove(KEY_CHAT).apply();
    }

    // --- Settings ---
    public boolean isShieldEnabled() {
        return prefs.getBoolean(KEY_SHIELD, true);
    }

    public void setShieldEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_SHIELD, enabled).apply();
    }

    public boolean isStrictFocusLockEnabled() {
        return prefs.getBoolean(KEY_STRICT_FOCUS, true);
    }

    public void setStrictFocusLockEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_STRICT_FOCUS, enabled).apply();
    }

    public String getStrictness() {
        return prefs.getString(KEY_STRICTNESS, STRICTNESS_BALANCED);
    }

    public void setStrictness(String strictness) {
        prefs.edit().putString(KEY_STRICTNESS, strictness).apply();
    }

    public String getGeminiApiKey() {
        return prefs.getString(KEY_GEMINI_KEY, "").trim();
    }

    public void setGeminiApiKey(String key) {
        prefs.edit().putString(KEY_GEMINI_KEY, key == null ? "" : key.trim()).apply();
    }

    public String getGeminiModel() {
        return prefs.getString(KEY_GEMINI_MODEL, "gemini-2.5-flash");
    }

    public void setGeminiModel(String model) {
        prefs.edit().putString(KEY_GEMINI_MODEL, (model == null || model.trim().isEmpty()) ? "gemini-2.5-flash" : model.trim()).apply();
    }

    public boolean isGeminiVerified() {
        return prefs.getBoolean(KEY_GEMINI_VERIFIED, false);
    }

    public void setGeminiVerified(boolean verified) {
        prefs.edit().putBoolean(KEY_GEMINI_VERIFIED, verified).apply();
    }

    public String getGeminiLastError() {
        return prefs.getString(KEY_GEMINI_LAST_ERROR, "");
    }

    public void setGeminiLastError(String error) {
        prefs.edit().putString(KEY_GEMINI_LAST_ERROR, error == null ? "" : error).apply();
    }

    // --- Pomodoro Config & Runtime State ---
    public int getFocusDurationMins() {
        return prefs.getInt(KEY_FOCUS_MINS, 25);
    }

    public void setFocusDurationMins(int mins) {
        prefs.edit().putInt(KEY_FOCUS_MINS, Math.max(5, Math.min(120, mins))).apply();
    }

    public int getShortBreakMins() {
        return prefs.getInt(KEY_SHORT_BREAK, 5);
    }

    public void setShortBreakMins(int mins) {
        prefs.edit().putInt(KEY_SHORT_BREAK, Math.max(1, Math.min(30, mins))).apply();
    }

    public int getLongBreakMins() {
        return prefs.getInt(KEY_LONG_BREAK, 15);
    }

    public void setLongBreakMins(int mins) {
        prefs.edit().putInt(KEY_LONG_BREAK, Math.max(5, Math.min(60, mins))).apply();
    }

    public void setFocusRuntimeState(boolean active, String phase, long endMillis, String intention) {
        prefs.edit()
                .putBoolean(KEY_FOCUS_ACTIVE, active)
                .putString(KEY_FOCUS_PHASE, phase)
                .putLong(KEY_FOCUS_END_MS, endMillis)
                .putString(KEY_FOCUS_INTENTION, intention == null ? "" : intention)
                .apply();
    }

    public boolean isFocusSessionActive() {
        if (!prefs.getBoolean(KEY_FOCUS_ACTIVE, false)) return false;
        long end = prefs.getLong(KEY_FOCUS_END_MS, 0L);
        return end > System.currentTimeMillis();
    }

    public boolean isStrictFocusBlockingNow() {
        return isStrictFocusLockEnabled()
                && isFocusSessionActive()
                && "focus".equals(getFocusPhase());
    }

    public String getFocusPhase() {
        return prefs.getString(KEY_FOCUS_PHASE, "focus");
    }

    public long getFocusEndMillis() {
        return prefs.getLong(KEY_FOCUS_END_MS, 0L);
    }

    public String getFocusIntention() {
        return prefs.getString(KEY_FOCUS_INTENTION, "");
    }

    public int getLastMilestoneShown() {
        return prefs.getInt(KEY_MILESTONE_LAST, 0);
    }

    public void setLastMilestoneShown(int val) {
        prefs.edit().putInt(KEY_MILESTONE_LAST, val).apply();
    }

    // --- Anti-Bypass Pass History (per target key, daily reset) ---
    private Map<String, PassHistoryRecord> getPassHistoryMap() {
        String raw = prefs.getString(KEY_PASS_HISTORY, null);
        if (raw == null) return new HashMap<>();
        try {
            Type type = new TypeToken<Map<String, PassHistoryRecord>>() {}.getType();
            Map<String, PassHistoryRecord> loaded = gson.fromJson(raw, type);
            return loaded != null ? loaded : new HashMap<>();
        } catch (Exception e) {
            return new HashMap<>();
        }
    }

    public PassHistoryRecord getPassHistory(String targetKey) {
        if (targetKey == null) targetKey = "";
        PassHistoryRecord r = getPassHistoryMap().get(targetKey);
        String today = todayKey();
        if (r == null || !today.equals(r.dateKey)) {
            PassHistoryRecord fresh = new PassHistoryRecord();
            fresh.dateKey = today;
            return fresh;
        }
        return r;
    }

    public void recordPassJustification(String targetKey, String reasonText) {
        if (targetKey == null) targetKey = "";
        Map<String, PassHistoryRecord> map = getPassHistoryMap();
        PassHistoryRecord r = getPassHistory(targetKey);
        r.dateKey = todayKey();
        r.countToday += 1;
        r.lastGrantedAtMs = System.currentTimeMillis();
        r.lastReasonNormalized = normalizeReason(reasonText);
        map.put(targetKey, r);
        prefs.edit().putString(KEY_PASS_HISTORY, gson.toJson(map)).apply();
    }

    public int getPassCooldownMinutes() {
        String s = getStrictness();
        if (STRICTNESS_FIRM.equals(s)) return 45;
        if (STRICTNESS_GENTLE.equals(s)) return 10;
        return 20; // Balanced
    }

    public int getMaxDailyPassesPerTarget() {
        String s = getStrictness();
        if (STRICTNESS_FIRM.equals(s)) return 1;
        if (STRICTNESS_GENTLE.equals(s)) return 3;
        return 2; // Balanced
    }

    public static String normalizeReason(String text) {
        if (text == null) return "";
        return text.toLowerCase(Locale.US).replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ").trim();
    }
}
