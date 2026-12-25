package com.aetheris.app.ai;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.aetheris.app.data.AetherisStore;
import com.aetheris.app.model.ChatMessage;
import com.aetheris.app.model.DayStats;
import com.aetheris.app.model.GuardedApp;
import com.aetheris.app.util.FormatUtil;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * Hybrid AI Companion & Pass Gatekeeper.
 * - Uses a fast, thoughtful built-in local gatekeeper by default (works offline, zero key, zero lag).
 * - Upgrades automatically to live Gemini reasoning when the user enters a Gemini API key in Settings.
 */
public class AetherisAiEngine {
    public interface Callback {
        void onReply(ChatMessage reply);
    }

    private static final MediaType JSON_TYPE = MediaType.get("application/json; charset=utf-8");
    private static final Pattern MINUTES_PATTERN = Pattern.compile("(\\d{1,3})\\s*(m|min|mins|minute|minutes)\\b");

    private static final String[] OFFLINE_BREAK_IDEAS = {
            "Step outside or look out a window at the sky for two minutes.",
            "Take a quick walk to the kitchen and drink a tall glass of water.",
            "Roll your shoulders back, stretch your neck, and take five slow breaths.",
            "Stand up, leave your phone on the desk, and walk around for three minutes.",
            "Close your eyes for 60 seconds and let them rest from the screen.",
            "Look at something far away—maybe the clouds or trees—to reset your focus.",
            "Tidy one tiny thing on your desk; it gives a clean mental reset without a feed."
    };

    private final Context appContext;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Random random = new Random();
    private final Gson gson = new Gson();
    private final OkHttpClient client = new OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build();

    public AetherisAiEngine(Context context) {
        this.appContext = context.getApplicationContext();
    }

    public void evaluateRequest(String userText, Callback callback) {
        final String apiKey = AetherisStore.get(appContext).getGeminiApiKey();
        executor.execute(() -> {
            ChatMessage reply = null;
            if (apiKey != null && !apiKey.isEmpty()) {
                reply = tryGeminiReply(apiKey, userText);
            }
            if (reply == null) {
                // Natural crisp pause for local engine so typing indicator feels alive
                try {
                    Thread.sleep(420);
                } catch (InterruptedException ignored) {
                }
                reply = buildLocalReply(userText);
            }
            final ChatMessage finalReply = reply;
            mainHandler.post(() -> callback.onReply(finalReply));
        });
    }

    private ChatMessage tryGeminiReply(String apiKey, String userText) {
        try {
            AetherisStore store = AetherisStore.get(appContext);
            String model = store.getGeminiModel();
            List<GuardedApp> guarded = store.getGuardedApps();
            StringBuilder appsList = new StringBuilder();
            for (GuardedApp a : guarded) {
                if (appsList.length() > 0) appsList.append(", ");
                appsList.append(a.label).append(" (").append(a.packageName).append(")");
            }
            DayStats today = store.getTodayStats();
            boolean focusActive = store.isFocusSessionActive() && "focus".equals(store.getFocusPhase());

            String systemPrompt = "You are Aetheris, a calm, warm, firm AI focus companion inside an Android app blocker. "
                    + "Your job is to protect the user's attention with kindness. "
                    + "User name: " + store.getProfile().getFirstName() + ". "
                    + "Strictness: " + store.getStrictness() + ". "
                    + "Focus session active right now: " + focusActive + ". "
                    + "Today's holds kept: " + today.holdsKept + ", passes granted: " + today.passesGranted + ". "
                    + "Guarded apps: " + (appsList.length() == 0 ? "none added yet" : appsList) + ". "
                    + "Rules: If the user asks to open a guarded app because they are bored, tired of studying, want a scroll break, or procrastinating, "
                    + "politely HOLD and suggest a screen-free break (walk, clouds, water, stretch). Do NOT give a pass easily. "
                    + "If the user has a genuinely important, urgent, work/study, or time-sensitive need (messaging family, lookup, ticket, work doc), "
                    + "grant a short timed pass (5, 10, or 15 min). "
                    + "Respond ONLY with valid JSON: {\"decision\":\"hold|pass|negotiate|none\",\"appName\":\"\",\"packageName\":\"\",\"minutes\":0,\"offlineSuggestion\":\"\",\"reply\":\"warm concise 1-3 sentence response\"}.";

            JsonObject payload = new JsonObject();
            JsonObject sys = new JsonObject();
            JsonArray sysParts = new JsonArray();
            JsonObject sp = new JsonObject();
            sp.addProperty("text", systemPrompt);
            sysParts.add(sp);
            sys.add("parts", sysParts);
            payload.add("system_instruction", sys);

            JsonArray contents = new JsonArray();
            JsonObject userContent = new JsonObject();
            userContent.addProperty("role", "user");
            JsonArray userParts = new JsonArray();
            JsonObject up = new JsonObject();
            up.addProperty("text", userText);
            userParts.add(up);
            userContent.add("parts", userParts);
            contents.add(userContent);
            payload.add("contents", contents);

            JsonObject genCfg = new JsonObject();
            genCfg.addProperty("responseMimeType", "application/json");
            genCfg.addProperty("temperature", 0.5);
            payload.add("generationConfig", genCfg);

            String url = "https://generativelanguage.googleapis.com/v1beta/models/"
                    + model + ":generateContent?key=" + apiKey;

            Request req = new Request.Builder()
                    .url(url)
                    .post(RequestBody.create(gson.toJson(payload), JSON_TYPE))
                    .build();

            try (Response resp = client.newCall(req).execute()) {
                if (!resp.isSuccessful() || resp.body() == null) return null;
                String body = resp.body().string();
                JsonObject root = JsonParser.parseString(body).getAsJsonObject();
                String rawJson = root.getAsJsonArray("candidates")
                        .get(0).getAsJsonObject()
                        .getAsJsonObject("content")
                        .getAsJsonArray("parts")
                        .get(0).getAsJsonObject()
                        .get("text").getAsString();

                JsonObject parsed = JsonParser.parseString(rawJson).getAsJsonObject();
                String replyText = parsed.has("reply") ? parsed.get("reply").getAsString() : "";
                if (replyText.isEmpty()) return null;

                ChatMessage msg = ChatMessage.bot(replyText);
                String decision = parsed.has("decision") ? parsed.get("decision").getAsString() : "none";
                String appName = parsed.has("appName") ? parsed.get("appName").getAsString() : "";
                String pkg = parsed.has("packageName") ? parsed.get("packageName").getAsString() : "";
                int mins = parsed.has("minutes") ? parsed.get("minutes").getAsInt() : 0;
                String offline = parsed.has("offlineSuggestion") ? parsed.get("offlineSuggestion").getAsString() : "";

                if (pkg.isEmpty() && !appName.isEmpty()) {
                    GuardedApp match = findAppMention(appName);
                    if (match != null) {
                        pkg = match.packageName;
                        appName = match.label;
                    }
                }

                if ("pass".equalsIgnoreCase(decision) && !pkg.isEmpty()) {
                    int safeMins = Math.max(5, Math.min(20, mins > 0 ? mins : 10));
                    long expiry = store.grantPass(pkg, safeMins);
                    msg.actionType = ChatMessage.ACTION_PASS;
                    msg.targetPackage = pkg;
                    msg.targetAppName = appName.isEmpty() ? pkg : appName;
                    msg.passMinutes = safeMins;
                    msg.passExpiryMillis = expiry;
                } else if ("hold".equalsIgnoreCase(decision)) {
                    msg.actionType = ChatMessage.ACTION_HOLD;
                    msg.targetPackage = pkg;
                    msg.targetAppName = appName;
                    msg.offlineSuggestion = offline.isEmpty() ? randomOfflineIdea() : offline;
                } else if ("negotiate".equalsIgnoreCase(decision)) {
                    msg.actionType = ChatMessage.ACTION_NEGOTIATE;
                    msg.targetPackage = pkg;
                    msg.targetAppName = appName;
                    msg.passMinutes = 5;
                    msg.offlineSuggestion = offline.isEmpty() ? randomOfflineIdea() : offline;
                }
                return msg;
            }
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private ChatMessage buildLocalReply(String rawText) {
        AetherisStore store = AetherisStore.get(appContext);
        String text = rawText == null ? "" : rawText.trim();
        String lower = text.toLowerCase(Locale.US);
        String firstName = store.getProfile().getFirstName();
        String strictness = store.getStrictness();
        boolean focusActive = store.isFocusSessionActive() && "focus".equals(store.getFocusPhase());
        DayStats today = store.getTodayStats();

        // 1. Weekly recap / progress check-in queries
        if (containsAny(lower, "recap", "weekly", "stats", "progress", "how am i doing", "summary")) {
            List<DayStats> week = store.getLast7DaysStats();
            int holds = 0, passes = 0, focusSessions = 0, reclaimed = 0;
            for (DayStats d : week) {
                holds += d.holdsKept;
                passes += d.passesGranted;
                focusSessions += d.focusSessions;
                reclaimed += d.reclaimedMinutes;
            }
            int total = holds + passes;
            int holdRate = total > 0 ? Math.round((holds * 100f) / total) : 100;
            ChatMessage m = ChatMessage.bot("Here's your last 7 days, " + firstName + ":\n"
                    + "• " + holds + " holds kept (" + holdRate + "% hold rate)\n"
                    + "• " + passes + " timed passes used\n"
                    + "• " + focusSessions + " focus blocks completed\n"
                    + "• " + FormatUtil.formatMinutesLong(reclaimed) + " reclaimed\n\n"
                    + (holds >= passes ? "You're steadily steering your own attention." : "Next week, try turning one extra impulse into a quick walk."));
            m.actionType = ChatMessage.ACTION_RECAP;
            return m;
        }

        // 2. Gratitude / stepping away / accepting hold
        if (containsAny(lower, "thanks", "thank you", "okay i'll skip", "never mind", "nevermind", "i'll go walk", "skip it")) {
            return ChatMessage.bot("Proud of you, " + firstName + ". Enjoy the quiet moment—I'm right here whenever you're back.");
        }

        // Detect mentioned guarded app and requested minutes
        GuardedApp mentioned = findAppMention(lower);
        int requestedMins = extractRequestedMinutes(lower);

        // Score boredom/impulse vs genuine need
        boolean mentionsBoredom = containsAny(lower,
                "bored", "boring", "scroll", "doomscroll", "break", "kill time", "just want to",
                "habit", "relax", "tired of studying", "procrastinat", "nothing to do", "reels", "shorts", "memes", "feed");

        boolean mentionsUrgentNeed = containsAny(lower,
                "urgent", "emergency", "important", "mom", "dad", "family", "boss", "doctor",
                "work", "client", "reply", "message back", "lecture", "assignment", "research",
                "study material", "pdf", "notes", "ticket", "flight", "map", "directions",
                "otp", "bank", "payment", "exam", "deadline", "class", "project", "meeting", "email", "verify");

        boolean asksToOpen = mentioned != null || containsAny(lower, "open", "pass", "unlock", "use", "let me", "access", "check");

        // 3. Explicit boredom / scrolling break request -> Hold warmly & firmly!
        if (asksToOpen && (mentionsBoredom || (!mentionsUrgentNeed && (focusActive || AetherisStore.STRICTNESS_FIRM.equals(strictness))))) {
            String appLabel = mentioned != null ? mentioned.label : "that app";
            String idea = randomOfflineIdea();
            String reply;
            if (focusActive) {
                long rem = Math.max(0, store.getFocusEndMillis() - System.currentTimeMillis());
                reply = "Hold on, " + firstName + " — you're in a focus block with "
                        + FormatUtil.formatCountdown(rem) + " left. "
                        + "A real break doesn't need a screen. " + idea;
            } else if (mentionsBoredom) {
                reply = "I hear you — studying gets heavy and boredom hits fast. "
                        + "I'm holding " + appLabel + " for now because scrolling rarely leaves you refreshed. "
                        + idea;
            } else {
                reply = "Before I hand over a pass for " + appLabel + ", pause for a second. "
                        + (today.passesGranted > 0
                        ? "You've already taken " + today.passesGranted + (today.passesGranted == 1 ? " pass" : " passes") + " today. "
                        : "")
                        + "Tell me what you actually need there — or take a real pause instead. " + idea;
            }
            ChatMessage m = ChatMessage.bot(reply);
            m.actionType = ChatMessage.ACTION_HOLD;
            m.targetPackage = mentioned != null ? mentioned.packageName : "";
            m.targetAppName = mentioned != null ? mentioned.label : "";
            m.offlineSuggestion = idea;
            return m;
        }

        // 4. Genuine / urgent need -> Grant clean timed pass!
        if (asksToOpen && mentionsUrgentNeed) {
            int passMins;
            if (requestedMins > 0) {
                passMins = Math.max(5, Math.min(20, requestedMins));
            } else if (containsAny(lower, "otp", "ticket", "verify", "reply", "quick")) {
                passMins = 5;
            } else if (containsAny(lower, "lecture", "research", "pdf", "assignment", "work", "meeting")) {
                passMins = 15;
            } else {
                passMins = 10;
            }

            if (mentioned != null) {
                long expiry = store.grantPass(mentioned.packageName, passMins);
                ChatMessage m = ChatMessage.bot("That sounds genuinely useful. I've opened a "
                        + passMins + "-minute pass for " + mentioned.label
                        + ". Handle what you need, then let it close cleanly.");
                m.actionType = ChatMessage.ACTION_PASS;
                m.targetPackage = mentioned.packageName;
                m.targetAppName = mentioned.label;
                m.passMinutes = passMins;
                m.passExpiryMillis = expiry;
                return m;
            } else {
                ChatMessage m = ChatMessage.bot("That sounds fair. Which app do you need to open? I can unlock a quick "
                        + passMins + "-minute pass once you name it.");
                return m;
            }
        }

        // 5. Borderline ask (e.g., "Open Instagram for 15 minutes" with no reason yet)
        if (asksToOpen && mentioned != null) {
            int offerMins = AetherisStore.STRICTNESS_GENTLE.equals(strictness)
                    ? (requestedMins > 0 ? Math.min(15, requestedMins) : 10)
                    : 5;
            String idea = randomOfflineIdea();
            if (AetherisStore.STRICTNESS_GENTLE.equals(strictness) && !focusActive) {
                long expiry = store.grantPass(mentioned.packageName, offerMins);
                ChatMessage m = ChatMessage.bot("Okay — opening a gentle " + offerMins + "-minute pass for "
                        + mentioned.label + ". Keep it intentional and step out when the timer ends.");
                m.actionType = ChatMessage.ACTION_PASS;
                m.targetPackage = mentioned.packageName;
                m.targetAppName = mentioned.label;
                m.passMinutes = offerMins;
                m.passExpiryMillis = expiry;
                return m;
            }
            ChatMessage m = ChatMessage.bot("I can hold or help with " + mentioned.label
                    + ". What brings you there right now? If it's just a quick pause, "
                    + idea.toLowerCase(Locale.US)
                    + " Or if you really need a brief check-in, I can unlock " + offerMins + " minutes.");
            m.actionType = ChatMessage.ACTION_NEGOTIATE;
            m.targetPackage = mentioned.packageName;
            m.targetAppName = mentioned.label;
            m.passMinutes = offerMins;
            m.offlineSuggestion = idea;
            return m;
        }

        // 6. Warm general check-in reply
        if (containsAny(lower, "focus", "study", "start", "pomodoro", "work")) {
            return ChatMessage.bot("Nice momentum, " + firstName + ". Head over to the Focus tab for a quiet Pomodoro block — "
                    + "I'll keep your guarded apps tucked away until your break.");
        }

        return ChatMessage.bot("I'm with you, " + firstName + ". If you need access to a guarded app, tell me which one and why — "
                + "or say \"weekly recap\" to check how your week is shaping up.");
    }

    private GuardedApp findAppMention(String textLower) {
        if (textLower == null || textLower.isEmpty()) return null;
        String q = textLower.toLowerCase(Locale.US);
        List<GuardedApp> apps = AetherisStore.get(appContext).getGuardedApps();
        for (GuardedApp app : apps) {
            if (app.label != null && !app.label.isEmpty() && q.contains(app.label.toLowerCase(Locale.US))) {
                return app;
            }
            if (app.packageName != null) {
                String[] parts = app.packageName.toLowerCase(Locale.US).split("\\.");
                String last = parts[parts.length - 1];
                if (last.length() >= 4 && q.contains(last)) {
                    return app;
                }
            }
        }
        // Soft alias matching against guarded apps
        for (GuardedApp app : apps) {
            String l = (app.label + " " + app.packageName).toLowerCase(Locale.US);
            if ((q.contains("insta") || q.contains("ig")) && l.contains("instagram")) return app;
            if ((q.contains("yt") || q.contains("youtube")) && l.contains("youtube")) return app;
            if (q.contains("browser") && (l.contains("chrome") || l.contains("browser") || l.contains("firefox"))) return app;
            if ((q.contains("twitter") || q.contains(" x ")) && (l.contains("twitter") || l.contains("x"))) return app;
            if (q.contains("tiktok") && (l.contains("tiktok") || l.contains("musically"))) return app;
        }
        return null;
    }

    private int extractRequestedMinutes(String lower) {
        Matcher m = MINUTES_PATTERN.matcher(lower);
        if (m.find()) {
            try {
                return Integer.parseInt(m.group(1));
            } catch (NumberFormatException ignored) {
            }
        }
        return 0;
    }

    private boolean containsAny(String haystack, String... needles) {
        for (String n : needles) {
            if (haystack.contains(n)) return true;
        }
        return false;
    }

    public String randomOfflineIdea() {
        return OFFLINE_BREAK_IDEAS[random.nextInt(OFFLINE_BREAK_IDEAS.length)];
    }

    public void shutdown() {
        executor.shutdownNow();
    }
}
