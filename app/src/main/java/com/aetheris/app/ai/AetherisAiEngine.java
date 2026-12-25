package com.aetheris.app.ai;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.aetheris.app.data.AetherisStore;
import com.aetheris.app.model.AppGroup;
import com.aetheris.app.model.ChatMessage;
import com.aetheris.app.model.DayStats;
import com.aetheris.app.model.GuardedApp;
import com.aetheris.app.util.FormatUtil;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.util.Arrays;
import java.util.Calendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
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
 * Hybrid AI Companion & Strict Gatekeeper (v1.1).
 * - Anti-bypass enforcement: cooldown timers, daily pass caps per strictness mode,
 *   anti-copy-paste / repeated-reason detection, and genuine specificity checks.
 * - Zero fake loopholes: holds never offer an easy bypass button.
 * - Rich, non-repeating offline engine + optional Gemini API upgrade.
 */
public class AetherisAiEngine {
    public interface Callback {
        void onReply(ChatMessage reply);
    }

    private static final MediaType JSON_TYPE = MediaType.get("application/json; charset=utf-8");
    private static final Pattern MINUTES_PATTERN = Pattern.compile("(\\d{1,3})\\s*(m|min|mins|minute|minutes)\\b");

    private static final Set<String> STOP_WORDS = new HashSet<>(Arrays.asList(
            "the", "and", "for", "with", "need", "open", "app", "please", "urgent", "urgently",
            "important", "just", "want", "have", "can", "you", "let", "use", "give", "pass",
            "minute", "minutes", "min", "mins", "now", "right", "very", "really", "bro", "hey"
    ));

    private static final String[] OFFLINE_BREAK_IDEAS = {
            "Step to a window and watch the sky or clouds for two quiet minutes.",
            "Walk to the kitchen and drink a tall glass of cold water — leave the phone behind.",
            "Roll your shoulders back, drop your jaw, and take five slow 4-second breaths.",
            "Stand up, leave your phone face-down, and walk around for three minutes.",
            "Close your eyes for 60 seconds and let the screen glare fade out.",
            "Pick one distant tree, rooftop, or building outside and focus on it for a minute.",
            "Stretch your arms overhead and shake out your wrists before starting again.",
            "Tidy one tiny square of your desk — crisp instant mental reset.",
            "Splash cool water on your face; it wakes you up faster than any feed.",
            "Put on one favorite song and listen with your eyes closed — zero scrolling.",
            "Jot one thing you're proud of finishing so far today on paper.",
            "Step onto the balcony or talk to someone nearby for a couple minutes.",
            "Make tea or coffee without carrying your phone to the kitchen.",
            "Stand near natural daylight for two minutes to reset your eyes."
    };

    private static final String[] BOREDOM_HOLD_BALANCED = {
            "I hear you, {name} — boredom hits hard mid-task. I'm holding {target} for now because scrolling rarely leaves you sharper.",
            "Totally fair to want a breather, {name}, just not a screen break. I'm keeping {target} paused while you actually recharge.",
            "That restless itch usually fades in 90 seconds if you step away. Holding {target} — give your brain a real pause.",
            "Study fatigue loves pretending a quick scroll will help. I'm holding {target} so you come back refreshed, not fogged out.",
            "I'm keeping the door closed on {target}, {name}. You asked me to guard your calm, and this is one of those moments.",
            "A break should refill your tank, not drain it further. Holding {target} right now — try something offline first.",
            "Let's outsmart autopilot for a minute. {target} stays on hold so you can take a break that actually feels good."
    };

    private static final String[] BOREDOM_HOLD_FIRM = {
            "Hard hold on {target}, {name}. Boredom isn't an emergency, and Firm mode means I don't cave.",
            "Nope — {target} stays locked. Scratching a boredom itch isn't worth your focus. Step away from the screen.",
            "Not unlocking {target} for a scroll break. You picked Firm strictness for real accountability — let's keep it.",
            "Holding {target} firmly. Five minutes of scrolling turns into forty fast. Go take a real screen-free break.",
            "That's a hard no on {target}, {name}. Go walk, stretch, or look outside instead."
    };

    private static final String[] VAGUE_URGENT_CHALLENGE = {
            "Saying \"urgent\" alone doesn't unlock {target}, {name}. What specific message, file, or task can't wait?",
            "Hold on — anyone can type \"urgent\". Tell me plainly what you actually need to finish inside {target}.",
            "I need a concrete reason before opening {target}, not just a label. What's the exact task right now?",
            "Slow down, {name}. If {target} is genuinely urgent, describe what you're doing there in one real sentence."
    };

    private static final String[] COOLDOWN_BLOCKED_REPLIES = {
            "Not yet, {name} — you just had a pass on {target}. Cooldown has {mins} min left so passes stay rare instead of a loop.",
            "I'm holding {target} firmly. You already took a pass recently ({mins} min cooldown remaining). No back-to-back unlocks.",
            "That's a loop I won't enable. {target} stays locked for {mins} more minutes — handle the rest later.",
            "Back-to-back passes defeat the whole point of Aetheris. {target} is cooling down ({mins} min left)."
    };

    private static final String[] DAILY_CAP_REACHED_REPLIES = {
            "You've hit your daily pass limit ({count}/{max}) for {target} in {mode} mode. It stays locked until tomorrow, {name}.",
            "No more passes left for {target} today ({count}/{max} used). Step away and protect the rest of your day.",
            "Limit reached — {target} already used all {max} passes for today. I'm holding the line until midnight."
    };

    private static final String[] REPEAT_LIE_REPLIES = {
            "You just used that exact same excuse for {target}, {name}. Copying it again won't unlock it — take a real break instead.",
            "Nice try, same reason twice in a row. I'm keeping {target} locked — you already handled that excuse on your last pass.",
            "I remember what you said last time. Repeating the same prompt won't bypass {target}, {name}."
    };

    private static final String[] NEGOTIATE_BALANCED = {
            "Before I unlock {target}, what's the actual mission inside? Be specific — one honest line.",
            "I can open {target} for a real task, {name}. What specifically do you need to do there?",
            "Pause before opening {target}: name the exact reason it can't wait until later."
    };

    private static final String[] NEGOTIATE_FIRM = {
            "Convince me, {name}. What concrete, necessary task requires {target} right now?",
            "Firm mode doesn't hand out blind passes for {target}. Tell me specifically why this cannot wait.",
            "Give me a real, specific reason for {target} — otherwise it stays closed."
    };

    private static final String[] PASS_GRANT_URGENT = {
            "Fair enough, {name} — unlocked {target} for {mins} minutes. Do that one task and close it cleanly. ({rem} left today before lock.)",
            "That sounds genuinely necessary. You've got {mins} minutes on {target}. Cooldown kicks in right after. ({rem} left today.)",
            "Approved: {mins} minutes on {target}. Purpose first, then step right back out. ({rem} left today.)"
    };

    private static final String[] PUSHBACK_REPLIES = {
            "I know the negotiation tactics, {name} — still holding {target}. No free pass loops here.",
            "Two minutes never stays two minutes. {target} stays locked until you step away or give a real task.",
            "That urge asking for 'just a peek' is exactly why Aetheris exists. Holding {target}.",
            "Staying firm on {target}, {name}. Take a real breath away from the screen."
    };

    private static final String[] SKIP_THANKS_REPLIES = {
            "Love that call, {name}. Enjoy the quiet moment — I'm right here when you're back.",
            "Clean win. Choosing the real world once makes it noticeably easier next time.",
            "Solid restraint, {name}. Enjoy a break without a glowing screen.",
            "Point straight back to your own focus. Nice work."
    };

    private static final String[] LATE_NIGHT_NOTES = {
            "Also, it's late — protecting your sleep pays off big tomorrow.",
            "Since it's past 10 PM, skipping the scroll will make tomorrow morning feel way lighter."
    };

    private static final String[] GENERAL_REPLIES = {
            "I'm right here, {name}. Name an app or group (with a real reason), or ask for your weekly recap.",
            "Ready whenever you are — tell me which group you're thinking of opening, or check your weekly stats.",
            "Quietly standing guard in {mode} mode. Ask about a group or hop into Focus for a block."
    };

    private static final String[] FOCUS_ENCOURAGEMENT = {
            "Love that energy, {name}. Hop into Focus for a clean Pomodoro block — I'll hold every group locked.",
            "Great moment to lock in. Start a timer on the Focus tab and put the phone face-down.",
            "Let's make the next 25 minutes count. Set one clear intention on the Focus tab and begin."
    };

    private final Context appContext;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Random random = new Random();
    private final Gson gson = new Gson();
    private final Map<String, Integer> lastPickedIndex = new HashMap<>();
    private final OkHttpClient client = new OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build();

    private String lastTargetKey = "";
    private String lastTargetLabel = "";
    private boolean lastWasNegotiation = false;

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
                try {
                    Thread.sleep(360);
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
            List<AppGroup> groups = store.getAppGroups();
            StringBuilder summary = new StringBuilder();
            for (AppGroup g : groups) {
                if (summary.length() > 0) summary.append("; ");
                summary.append("Group '").append(g.name).append("' (limit ").append(g.thresholdMinutes)
                        .append("m): ").append(g.appLabels.values());
            }
            String strictness = store.getStrictness();
            boolean focusActive = store.isFocusSessionActive() && "focus".equals(store.getFocusPhase());

            TargetMatch m = findTargetMatch(userText.toLowerCase(Locale.US));
            String passContext = "";
            if (m != null) {
                AetherisStore.PassHistoryRecord h = store.getPassHistory(m.passKey);
                passContext = "Target '" + m.label + "' passes used today: " + h.countToday + "/"
                        + store.getMaxDailyPassesPerTarget()
                        + ", previous reason: '" + h.lastReasonNormalized + "'.";
            }

            String systemPrompt = "You are Aetheris, a strict, warm, anti-bypass AI focus gatekeeper. "
                    + "User: " + store.getProfile().getFirstName() + ". Strictness: " + strictness + ". "
                    + "Focus active: " + focusActive + ". " + passContext + " "
                    + "Groups: " + (summary.length() == 0 ? "none" : summary) + ". "
                    + "Rules: NEVER easily grant passes. Reject vague words like 'urgent' without specific details. "
                    + "Reject repeated excuses or boredom/scrolling requests firmly and suggest an offline break. "
                    + "Only grant a pass (5-15 min) for a genuinely specific, non-repeated, necessary task, and NEVER exceed daily pass limit. "
                    + "Respond ONLY JSON: {\"decision\":\"hold|pass|negotiate|none\",\"appName\":\"\",\"packageName\":\"\",\"minutes\":0,\"offlineSuggestion\":\"\",\"reply\":\"natural 1-3 sentence reply\"}.";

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
            genCfg.addProperty("temperature", 0.72);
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
                    TargetMatch match = findTargetMatch(appName.toLowerCase(Locale.US));
                    if (match != null) {
                        pkg = match.passKey;
                        appName = match.label;
                    }
                }

                // Hard local guardrail: even live Gemini CANNOT override cooldown or daily cap!
                if ("pass".equalsIgnoreCase(decision) && !pkg.isEmpty()) {
                    AetherisStore.PassHistoryRecord hist = store.getPassHistory(pkg);
                    int maxDaily = store.getMaxDailyPassesPerTarget();
                    long elapsedMins = (System.currentTimeMillis() - hist.lastGrantedAtMs) / 60_000L;
                    int cooldown = store.getPassCooldownMinutes();
                    if (hist.countToday >= maxDaily || (hist.lastGrantedAtMs > 0 && elapsedMins < cooldown)) {
                        msg.actionType = ChatMessage.ACTION_HOLD;
                        msg.text = hist.countToday >= maxDaily
                                ? "Daily pass limit reached (" + hist.countToday + "/" + maxDaily + ") for "
                                + (appName.isEmpty() ? store.getFriendlyPassName(pkg) : appName) + ". Locked until tomorrow."
                                : "Cooldown active (" + Math.max(1, cooldown - elapsedMins) + "m left). No back-to-back passes.";
                        msg.targetPackage = pkg;
                        msg.targetAppName = appName;
                        return msg;
                    }
                    int safeMins = Math.max(5, Math.min(15, mins > 0 ? mins : 10));
                    long expiry = store.grantPass(pkg, safeMins);
                    store.recordPassJustification(pkg, userText);
                    msg.actionType = ChatMessage.ACTION_PASS;
                    msg.targetPackage = pkg;
                    msg.targetAppName = appName.isEmpty() ? store.getFriendlyPassName(pkg) : appName;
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
        String name = store.getProfile().getFirstName();
        String strictness = store.getStrictness();
        String modeLabel = capitalize(strictness);
        boolean isGentle = AetherisStore.STRICTNESS_GENTLE.equals(strictness);
        boolean isFirm = AetherisStore.STRICTNESS_FIRM.equals(strictness);
        boolean focusActive = store.isFocusSessionActive() && "focus".equals(store.getFocusPhase());
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        boolean isLateNight = (hour >= 22 || hour < 5);

        // 1. Weekly recap
        if (containsAny(lower, "recap", "weekly", "stats", "progress", "how am i doing", "summary", "report")) {
            lastWasNegotiation = false;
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
            ChatMessage m = ChatMessage.bot("Your last 7 days, " + name + ":\n"
                    + "• " + holds + " holds kept (" + holdRate + "% hold rate)\n"
                    + "• " + passes + " passes used\n"
                    + "• " + focusSessions + " focus blocks\n"
                    + "• " + FormatUtil.formatMinutesLong(reclaimed) + " reclaimed\n\n"
                    + (holds >= passes ? "You're genuinely steering your attention." : "Turn one extra urge into a walk this week and watch this flip."));
            m.actionType = ChatMessage.ACTION_RECAP;
            return m;
        }

        // 2. Accepting hold / stepping away
        if (containsAny(lower, "thanks", "thank you", "skip it", "i'll skip", "never mind", "nevermind", "i'll walk", "going offline", "fair point", "good call")) {
            lastWasNegotiation = false;
            return ChatMessage.bot(pickNoRepeat("skip", SKIP_THANKS_REPLIES).replace("{name}", name));
        }

        TargetMatch match = findTargetMatch(lower);
        boolean hasReasonKeyword = containsAny(lower,
                "urgent", "emergency", "important", "mom", "dad", "family", "boss", "doctor",
                "work", "client", "reply", "message", "call", "text", "lecture", "assignment",
                "research", "study material", "pdf", "notes", "ticket", "flight", "map", "directions",
                "otp", "bank", "payment", "exam", "deadline", "class", "project", "meeting", "email",
                "verify", "submit", "upload", "schedule", "calendar", "send", "download", "homework", "code", "fix");

        boolean mentionsBoredom = containsAny(lower,
                "bored", "boring", "scroll", "doomscroll", "doom scroll", "kill time", "habit", "relax",
                "tired of studying", "procrastinat", "nothing to do", "reels", "shorts", "memes",
                "feed", "break", "time pass", "timepass", "fun", "play", "rest");

        if (match == null && lastWasNegotiation && !lastTargetKey.isEmpty()
                && (hasReasonKeyword || mentionsBoredom || countMeaningfulWords(lower) >= 3)) {
            match = new TargetMatch(lastTargetKey, lastTargetLabel);
        }

        boolean isPushback = containsAny(lower, "please", "pls", "come on", "cmon", "just 2 min", "just 1 min", "stop blocking", "unlock it", "unfair", "bro", "again");
        boolean asksToOpen = match != null || containsAny(lower, "open", "pass", "unlock", "use", "let me", "access", "check");

        // 3. Pushback without a real reason -> Firm hold
        if (isPushback && !hasReasonKeyword) {
            String targetName = lastTargetLabel.isEmpty() ? "that app" : lastTargetLabel;
            ChatMessage m = ChatMessage.bot(pickNoRepeat("pushback", PUSHBACK_REPLIES)
                    .replace("{name}", name).replace("{target}", targetName) + " " + randomOfflineIdea());
            m.actionType = ChatMessage.ACTION_HOLD;
            m.targetPackage = lastTargetKey;
            m.targetAppName = lastTargetLabel;
            return m;
        }

        // 4. Anti-bypass checks BEFORE granting ANY pass for a target!
        if (match != null && (asksToOpen || lastWasNegotiation)) {
            AetherisStore.PassHistoryRecord hist = store.getPassHistory(match.passKey);
            int maxDaily = store.getMaxDailyPassesPerTarget();
            int cooldownMins = store.getPassCooldownMinutes();
            long minsSinceLast = hist.lastGrantedAtMs > 0
                    ? (System.currentTimeMillis() - hist.lastGrantedAtMs) / 60_000L
                    : 9999L;

            // 4a. Daily pass cap reached -> HARD LOCK until tomorrow!
            if (hist.countToday >= maxDaily && !mentionsBoredom) {
                lastWasNegotiation = false;
                ChatMessage m = ChatMessage.bot(pickNoRepeat("dailycap", DAILY_CAP_REACHED_REPLIES)
                        .replace("{name}", name)
                        .replace("{target}", match.label)
                        .replace("{count}", String.valueOf(hist.countToday))
                        .replace("{max}", String.valueOf(maxDaily))
                        .replace("{mode}", modeLabel) + " " + randomOfflineIdea());
                m.actionType = ChatMessage.ACTION_HOLD;
                m.targetPackage = match.passKey;
                m.targetAppName = match.label;
                return m;
            }

            // 4b. Cooldown active -> HARD LOCK against rapid back-to-back pass spam!
            if (hist.lastGrantedAtMs > 0 && minsSinceLast < cooldownMins && !mentionsBoredom) {
                long left = Math.max(1, cooldownMins - minsSinceLast);
                lastWasNegotiation = false;
                ChatMessage m = ChatMessage.bot(pickNoRepeat("cooldown", COOLDOWN_BLOCKED_REPLIES)
                        .replace("{name}", name)
                        .replace("{target}", match.label)
                        .replace("{mins}", String.valueOf(left)) + " " + randomOfflineIdea());
                m.actionType = ChatMessage.ACTION_HOLD;
                m.targetPackage = match.passKey;
                m.targetAppName = match.label;
                return m;
            }

            // 4c. Repeated / copy-pasted excuse detection!
            String norm = AetherisStore.normalizeReason(text);
            if (!hist.lastReasonNormalized.isEmpty() && isSimilarReason(norm, hist.lastReasonNormalized)) {
                lastWasNegotiation = false;
                ChatMessage m = ChatMessage.bot(pickNoRepeat("repeat", REPEAT_LIE_REPLIES)
                        .replace("{name}", name).replace("{target}", match.label) + " " + randomOfflineIdea());
                m.actionType = ChatMessage.ACTION_HOLD;
                m.targetPackage = match.passKey;
                m.targetAppName = match.label;
                return m;
            }
        }

        // 5. Boredom / doomscroll / rest break -> STRICT HOLD (no easy pass button!)
        if (asksToOpen && mentionsBoredom) {
            String targetLabel = match != null ? match.label : "that app";
            if (match != null) {
                lastTargetKey = match.passKey;
                lastTargetLabel = match.label;
            }
            lastWasNegotiation = false;
            String idea = randomOfflineIdea();
            String lateNote = isLateNight ? " " + pickNoRepeat("late", LATE_NIGHT_NOTES) : "";

            if (focusActive) {
                long rem = Math.max(0, store.getFocusEndMillis() - System.currentTimeMillis());
                ChatMessage m = ChatMessage.bot("You're mid-focus block (" + FormatUtil.formatCountdown(rem)
                        + " left). Holding " + targetLabel + " so your streak stays clean. " + idea + lateNote);
                m.actionType = ChatMessage.ACTION_HOLD;
                m.targetPackage = match != null ? match.passKey : "";
                m.targetAppName = targetLabel;
                m.offlineSuggestion = idea;
                return m;
            }

            String[] pool = isFirm ? BOREDOM_HOLD_FIRM : BOREDOM_HOLD_BALANCED;
            ChatMessage m = ChatMessage.bot(pickNoRepeat(isFirm ? "bfirm" : "bbal", pool)
                    .replace("{name}", name).replace("{target}", targetLabel) + " " + idea + lateNote);
            m.actionType = ChatMessage.ACTION_HOLD;
            m.targetPackage = match != null ? match.passKey : "";
            m.targetAppName = targetLabel;
            m.offlineSuggestion = idea;
            return m;
        }

        // 6. Genuine / urgent need — MUST contain SPECIFIC context, not just the word "urgent"!
        if (asksToOpen && hasReasonKeyword) {
            boolean isConcreteTask = containsAny(lower,
                    "mom", "dad", "brother", "sister", "doctor", "boss", "client", "teacher", "professor",
                    "pdf", "notes", "assignment", "homework", "lecture", "research", "project", "meeting",
                    "otp", "bank", "payment", "ticket", "flight", "train", "map", "directions",
                    "submit", "upload", "download", "exam", "deadline", "schedule", "invoice", "email", "code");
            int specificWords = countMeaningfulWords(lower);
            boolean lazyUrgent = !isConcreteTask && specificWords < 2;

            if (match != null && lazyUrgent && !isGentle) {
                lastTargetKey = match.passKey;
                lastTargetLabel = match.label;
                lastWasNegotiation = true;
                ChatMessage m = ChatMessage.bot(pickNoRepeat("vague", VAGUE_URGENT_CHALLENGE)
                        .replace("{name}", name).replace("{target}", match.label));
                m.actionType = ChatMessage.ACTION_NEGOTIATE;
                m.targetPackage = match.passKey;
                m.targetAppName = match.label;
                return m;
            }

            if (match == null) {
                lastWasNegotiation = true;
                return ChatMessage.bot("Tell me which app or group you need, plus the exact task — I'll evaluate a short pass.");
            }

            int requestedMins = extractRequestedMinutes(lower);
            int baseMins = requestedMins > 0 ? requestedMins
                    : (containsAny(lower, "otp", "ticket", "verify", "reply", "quick") ? 5
                    : (containsAny(lower, "lecture", "research", "pdf", "assignment", "project", "meeting") ? 15 : 8));
            int passMins = isFirm ? (focusActive ? 5 : Math.min(8, Math.max(5, baseMins)))
                    : (isGentle ? Math.min(15, Math.max(5, baseMins)) : Math.min(12, Math.max(5, baseMins)));

            long expiry = store.grantPass(match.passKey, passMins);
            store.recordPassJustification(match.passKey, text);
            int usedNow = store.getPassHistory(match.passKey).countToday;
            int leftToday = Math.max(0, store.getMaxDailyPassesPerTarget() - usedNow);
            String remLabel = leftToday == 0 ? "0 passes" : (leftToday == 1 ? "1 pass" : leftToday + " passes");

            lastWasNegotiation = false;
            lastTargetKey = match.passKey;
            lastTargetLabel = match.label;

            ChatMessage m = ChatMessage.bot(pickNoRepeat("pass", PASS_GRANT_URGENT)
                    .replace("{name}", name)
                    .replace("{target}", match.label)
                    .replace("{mins}", String.valueOf(passMins))
                    .replace("{rem}", remLabel));
            m.actionType = ChatMessage.ACTION_PASS;
            m.targetPackage = match.passKey;
            m.targetAppName = match.label;
            m.passMinutes = passMins;
            m.passExpiryMillis = expiry;
            return m;
        }

        // 7. Vague open request with NO reason yet -> Ask for concrete reason! (NO free auto-pass!)
        if (asksToOpen && match != null) {
            lastTargetKey = match.passKey;
            lastTargetLabel = match.label;
            lastWasNegotiation = true;
            String[] pool = isFirm ? NEGOTIATE_FIRM : NEGOTIATE_BALANCED;
            ChatMessage m = ChatMessage.bot(pickNoRepeat(isFirm ? "nfirm" : "nbal", pool)
                    .replace("{name}", name).replace("{target}", match.label));
            m.actionType = ChatMessage.ACTION_NEGOTIATE;
            m.targetPackage = match.passKey;
            m.targetAppName = match.label;
            m.offlineSuggestion = randomOfflineIdea();
            return m;
        }

        // 8. Focus motivation
        if (containsAny(lower, "focus", "study", "start", "pomodoro", "work", "concentrate")) {
            lastWasNegotiation = false;
            return ChatMessage.bot(pickNoRepeat("focus", FOCUS_ENCOURAGEMENT).replace("{name}", name));
        }

        if (containsAny(lower, "hi", "hello", "hey", "yo", "sup")) {
            return ChatMessage.bot("Hey " + name + " — guarding in " + modeLabel
                    + " mode (max " + store.getMaxDailyPassesPerTarget() + "/day per group, "
                    + store.getPassCooldownMinutes() + "m cooldown). What's up?");
        }

        return ChatMessage.bot(pickNoRepeat("general", GENERAL_REPLIES)
                .replace("{name}", name).replace("{mode}", modeLabel));
    }

    private int countMeaningfulWords(String normalizedLower) {
        String[] parts = normalizedLower.replaceAll("[^a-z0-9 ]", " ").split("\\s+");
        int count = 0;
        for (String w : parts) {
            if (w.length() >= 3 && !STOP_WORDS.contains(w)) count++;
        }
        return count;
    }

    private boolean isSimilarReason(String a, String b) {
        if (a.isEmpty() || b.isEmpty()) return false;
        if (a.equals(b)) return true;
        Set<String> setA = new HashSet<>(Arrays.asList(a.split(" ")));
        Set<String> setB = new HashSet<>(Arrays.asList(b.split(" ")));
        setA.retainAll(STOP_WORDS.isEmpty() ? new HashSet<>() : setB);
        int overlap = setA.size();
        int minLen = Math.min(a.split(" ").length, b.split(" ").length);
        return minLen >= 2 && (overlap / (float) minLen) >= 0.75f;
    }

    private static class TargetMatch {
        final String passKey;
        final String label;
        TargetMatch(String passKey, String label) {
            this.passKey = passKey;
            this.label = label;
        }
    }

    private TargetMatch findTargetMatch(String q) {
        if (q == null || q.isEmpty()) return null;
        List<AppGroup> groups = AetherisStore.get(appContext).getAppGroups();
        for (AppGroup g : groups) {
            if (g.name != null && !g.name.isEmpty() && q.contains(g.name.toLowerCase(Locale.US))) {
                return new TargetMatch("group:" + g.id, g.name);
            }
        }
        for (AppGroup g : groups) {
            if (g.packageNames == null) continue;
            for (String pkg : g.packageNames) {
                String lbl = g.getLabelFor(pkg);
                if (lbl != null && !lbl.isEmpty() && q.contains(lbl.toLowerCase(Locale.US))) {
                    return new TargetMatch(pkg, lbl);
                }
                String[] parts = pkg.toLowerCase(Locale.US).split("\\.");
                String last = parts[parts.length - 1];
                if (last.length() >= 4 && q.contains(last)) {
                    return new TargetMatch(pkg, lbl);
                }
                String lowerAll = (lbl + " " + pkg).toLowerCase(Locale.US);
                if ((q.contains("insta") || q.contains(" ig ")) && lowerAll.contains("instagram")) return new TargetMatch(pkg, lbl);
                if ((q.contains("yt") || q.contains("youtube")) && lowerAll.contains("youtube")) return new TargetMatch(pkg, lbl);
                if (q.contains("chrome") && lowerAll.contains("chrome")) return new TargetMatch(pkg, lbl);
                if (q.contains("browser") && (lowerAll.contains("chrome") || lowerAll.contains("browser") || lowerAll.contains("firefox"))) return new TargetMatch(pkg, lbl);
                if (q.contains("tiktok") && (lowerAll.contains("tiktok") || lowerAll.contains("musically"))) return new TargetMatch(pkg, lbl);
            }
        }
        for (GuardedApp app : AetherisStore.get(appContext).getFlattenedGuardedApps()) {
            if (app.label != null && q.contains(app.label.toLowerCase(Locale.US))) {
                return new TargetMatch(app.packageName, app.label);
            }
        }
        return null;
    }

    private String pickNoRepeat(String poolKey, String[] pool) {
        if (pool.length == 1) return pool[0];
        Integer prev = lastPickedIndex.get(poolKey);
        int idx = random.nextInt(pool.length);
        if (prev != null && idx == prev) {
            idx = (idx + 1 + random.nextInt(pool.length - 1)) % pool.length;
        }
        lastPickedIndex.put(poolKey, idx);
        return pool[idx];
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

    private String capitalize(String s) {
        if (s == null || s.isEmpty()) return "Balanced";
        return s.substring(0, 1).toUpperCase(Locale.US) + s.substring(1);
    }

    public String randomOfflineIdea() {
        return pickNoRepeat("offline", OFFLINE_BREAK_IDEAS);
    }

    public void shutdown() {
        executor.shutdownNow();
    }
}
