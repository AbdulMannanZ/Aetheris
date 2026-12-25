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
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.util.ArrayList;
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
 * Hybrid AI Companion & Strict Gatekeeper (v1.2).
 * Fixes:
 * - Auto-discovers a working Gemini Flash model straight from Google's /v1beta/models list
 *   so stale/deprecated model names never silently break.
 * - Sends real multi-turn conversation history so Gemini remembers prior turns.
 * - Safely skips "thought" parts and strips markdown code fences before parsing JSON.
 * - Never fails silently: surfaces exact HTTP/network errors in UI status & inline notices.
 * - Hard-enforces local daily pass caps & cooldowns even on live Gemini approvals.
 */
public class AetherisAiEngine {
    public interface Callback {
        void onReply(ChatMessage reply, boolean usedLiveGemini, String liveError);
    }

    public interface VerifyCallback {
        void onResult(boolean ok, String modelName, String message);
    }

    private static final MediaType JSON_TYPE = MediaType.get("application/json; charset=utf-8");
    private static final Pattern MINUTES_PATTERN = Pattern.compile("(\\d{1,3})\\s*(m|min|mins|minute|minutes)\\b");

    private static final String[] PREFERRED_MODEL_FALLBACKS = {
            "gemini-2.5-flash",
            "gemini-2.0-flash",
            "gemini-flash-latest",
            "gemini-2.5-flash-lite",
            "gemini-2.0-flash-lite"
    };

    private static final Set<String> STOP_WORDS = new HashSet<>(Arrays.asList(
            "the", "and", "for", "with", "need", "open", "app", "please", "urgent", "urgently",
            "important", "just", "want", "have", "can", "you", "let", "use", "give", "pass",
            "minute", "minutes", "min", "mins", "now", "right", "very", "really", "bro", "hey"
    ));

    private static final String[] OFFLINE_BREAK_IDEAS = {
            "Step to a window and look at the sky or clouds for two quiet minutes.",
            "Walk to the kitchen and drink a tall glass of cold water — leave the phone behind.",
            "Roll your shoulders back, relax your jaw, and take five slow 4-second breaths.",
            "Stand up, leave your phone face-down, and walk around for three minutes.",
            "Close your eyes for 60 seconds and let the screen glare fade out.",
            "Stretch your arms overhead and shake out your wrists before starting again.",
            "Tidy one tiny square of your desk for a crisp mental reset.",
            "Splash cool water on your face — faster reset than any feed.",
            "Listen to one favorite song with your eyes closed — zero scrolling."
    };

    private final Context appContext;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final Random random = new Random();
    private final Gson gson = new Gson();
    private final Map<String, Integer> lastPickedIndex = new HashMap<>();
    private final OkHttpClient client = new OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .build();

    private String lastTargetKey = "";
    private String lastTargetLabel = "";
    private boolean lastWasNegotiation = false;

    public AetherisAiEngine(Context context) {
        this.appContext = context.getApplicationContext();
    }

    /**
     * Queries Google's /v1beta/models endpoint with the user's key, automatically selects
     * the best live Flash model supporting generateContent, and verifies it with a quick ping.
     */
    public void verifyAndSelectModel(String apiKey, VerifyCallback callback) {
        final String cleanKey = apiKey == null ? "" : apiKey.trim();
        final AetherisStore store = AetherisStore.get(appContext);

        if (cleanKey.isEmpty()) {
            store.setGeminiApiKey("");
            store.setGeminiVerified(false);
            store.setGeminiLastError("");
            mainHandler.post(() -> callback.onResult(true, "", "Switched to built-in offline gatekeeper."));
            return;
        }

        executor.execute(() -> {
            String bestModel = null;
            String error = null;

            try {
                // Step 1: Discover models actually enabled on THIS API key
                String listUrl = "https://generativelanguage.googleapis.com/v1beta/models?key=" + cleanKey;
                Request listReq = new Request.Builder().url(listUrl).get().build();
                try (Response resp = client.newCall(listReq).execute()) {
                    String body = resp.body() != null ? resp.body().string() : "";
                    if (!resp.isSuccessful()) {
                        error = extractGoogleError(resp.code(), body);
                    } else {
                        List<String> available = parseSupportedFlashModels(body);
                        if (!available.isEmpty()) {
                            bestModel = pickBestModel(available);
                        } else {
                            error = "Key accepted, but no generateContent Gemini models were found.";
                        }
                    }
                }

                // Step 2: Run a tiny live ping to confirm generateContent succeeds
                if (bestModel != null && error == null) {
                    String pingError = pingModel(cleanKey, bestModel);
                    if (pingError != null) {
                        // Try remaining fallback names if ping failed
                        boolean ok = false;
                        for (String candidate : PREFERRED_MODEL_FALLBACKS) {
                            if (candidate.equals(bestModel)) continue;
                            if (pingModel(cleanKey, candidate) == null) {
                                bestModel = candidate;
                                ok = true;
                                break;
                            }
                        }
                        if (!ok) error = pingError;
                    }
                }
            } catch (IOException e) {
                error = "Network error: " + e.getMessage();
            } catch (Exception e) {
                error = "Verification error: " + e.getMessage();
            }

            final boolean success = (error == null && bestModel != null);
            final String chosenModel = bestModel != null ? bestModel : "";
            final String msg;
            if (success) {
                store.setGeminiApiKey(cleanKey);
                store.setGeminiModel(chosenModel);
                store.setGeminiVerified(true);
                store.setGeminiLastError("");
                msg = "Connected to " + chosenModel;
            } else {
                store.setGeminiApiKey(cleanKey);
                store.setGeminiVerified(false);
                store.setGeminiLastError(error != null ? error : "Unknown error");
                msg = error != null ? error : "Could not verify Gemini key.";
            }
            mainHandler.post(() -> callback.onResult(success, chosenModel, msg));
        });
    }

    private String pingModel(String apiKey, String model) {
        try {
            JsonObject payload = new JsonObject();
            JsonArray contents = new JsonArray();
            JsonObject c = new JsonObject();
            JsonArray parts = new JsonArray();
            JsonObject p = new JsonObject();
            p.addProperty("text", "Reply with OK");
            parts.add(p);
            c.add("parts", parts);
            contents.add(c);
            payload.add("contents", contents);

            String url = "https://generativelanguage.googleapis.com/v1beta/models/"
                    + model + ":generateContent?key=" + apiKey;
            Request req = new Request.Builder()
                    .url(url)
                    .post(RequestBody.create(gson.toJson(payload), JSON_TYPE))
                    .build();
            try (Response resp = client.newCall(req).execute()) {
                if (resp.isSuccessful()) return null;
                String body = resp.body() != null ? resp.body().string() : "";
                return extractGoogleError(resp.code(), body);
            }
        } catch (IOException e) {
            return "Network error: " + e.getMessage();
        }
    }

    private List<String> parseSupportedFlashModels(String jsonBody) {
        List<String> flashModels = new ArrayList<>();
        List<String> otherModels = new ArrayList<>();
        try {
            JsonObject root = JsonParser.parseString(jsonBody).getAsJsonObject();
            JsonArray models = root.getAsJsonArray("models");
            if (models == null) return flashModels;
            for (JsonElement el : models) {
                JsonObject m = el.getAsJsonObject();
                if (!m.has("name")) continue;
                String fullName = m.get("name").getAsString();
                String shortName = fullName.startsWith("models/") ? fullName.substring(7) : fullName;
                boolean supportsGen = false;
                if (m.has("supportedGenerationMethods")) {
                    for (JsonElement meth : m.getAsJsonArray("supportedGenerationMethods")) {
                        if ("generateContent".equals(meth.getAsString())) {
                            supportsGen = true;
                            break;
                        }
                    }
                }
                if (!supportsGen) continue;
                String lower = shortName.toLowerCase(Locale.US);
                if (lower.contains("embedding") || lower.contains("tts") || lower.contains("imagen") || lower.contains("veo")) {
                    continue;
                }
                if (lower.startsWith("gemini") && lower.contains("flash")) {
                    flashModels.add(shortName);
                } else if (lower.startsWith("gemini")) {
                    otherModels.add(shortName);
                }
            }
        } catch (Exception ignored) {
        }
        return flashModels.isEmpty() ? otherModels : flashModels;
    }

    private String pickBestModel(List<String> available) {
        // Prefer latest stable flash models (3.x -> 2.5 -> 2.0 -> flash-latest -> first available)
        String[] priorities = {
                "gemini-3.6-flash",
                "gemini-3.8-flash",
                "gemini-3.5-flash",
                "gemini-3-flash-preview",
                "gemini-2.5-flash",
                "gemini-2.0-flash",
                "gemini-flash-latest",
                "gemini-2.5-flash-lite",
                "gemini-2.0-flash-lite"
        };
        for (String p : priorities) {
            if (available.contains(p)) return p;
        }
        return available.get(0);
    }

    private String extractGoogleError(int httpCode, String body) {
        try {
            JsonObject obj = JsonParser.parseString(body).getAsJsonObject();
            if (obj.has("error") && obj.getAsJsonObject("error").has("message")) {
                String m = obj.getAsJsonObject("error").get("message").getAsString();
                if (m.length() > 140) m = m.substring(0, 140) + "…";
                return "HTTP " + httpCode + ": " + m;
            }
        } catch (Exception ignored) {
        }
        if (httpCode == 400) return "HTTP 400: Invalid API key or request format.";
        if (httpCode == 403) return "HTTP 403: API key unauthorized or restricted.";
        if (httpCode == 404) return "HTTP 404: Selected Gemini model not found.";
        if (httpCode == 429) return "HTTP 429: Rate limit or quota exceeded.";
        return "HTTP " + httpCode + " error from Gemini API.";
    }

    public void evaluateRequest(String userText, List<ChatMessage> history, Callback callback) {
        final AetherisStore store = AetherisStore.get(appContext);
        final String apiKey = store.getGeminiApiKey();
        final List<ChatMessage> historySnapshot = history != null ? new ArrayList<>(history) : new ArrayList<>();

        executor.execute(() -> {
            if (apiKey != null && !apiKey.isEmpty()) {
                GeminiResult res = tryGeminiReply(apiKey, userText, historySnapshot);
                if (res.reply != null) {
                    store.setGeminiVerified(true);
                    store.setGeminiLastError("");
                    mainHandler.post(() -> callback.onReply(res.reply, true, ""));
                    return;
                } else {
                    String err = res.error != null ? res.error : "Gemini request failed.";
                    store.setGeminiLastError(err);
                    // Surface real error honestly instead of silently faking Gemini!
                    ChatMessage fallback = buildLocalReply(userText);
                    mainHandler.post(() -> callback.onReply(fallback, false, err));
                    return;
                }
            }
            try {
                Thread.sleep(320);
            } catch (InterruptedException ignored) {
            }
            ChatMessage local = buildLocalReply(userText);
            mainHandler.post(() -> callback.onReply(local, false, ""));
        });
    }

    private static class GeminiResult {
        final ChatMessage reply;
        final String error;
        GeminiResult(ChatMessage reply, String error) {
            this.reply = reply;
            this.error = error;
        }
    }

    private GeminiResult tryGeminiReply(String apiKey, String userText, List<ChatMessage> history) {
        AetherisStore store = AetherisStore.get(appContext);
        String activeModel = store.getGeminiModel();
        if (activeModel == null || activeModel.trim().isEmpty()) {
            activeModel = "gemini-2.5-flash";
        }

        // First try configured model; if 404, auto-rediscover once and retry!
        GeminiResult first = callGeminiModel(apiKey, activeModel, userText, history);
        if (first.reply != null) return first;

        if (first.error != null && (first.error.contains("HTTP 404") || first.error.contains("not found"))) {
            try {
                String listUrl = "https://generativelanguage.googleapis.com/v1beta/models?key=" + apiKey;
                try (Response resp = client.newCall(new Request.Builder().url(listUrl).get().build()).execute()) {
                    if (resp.isSuccessful() && resp.body() != null) {
                        List<String> avail = parseSupportedFlashModels(resp.body().string());
                        if (!avail.isEmpty()) {
                            String recovered = pickBestModel(avail);
                            store.setGeminiModel(recovered);
                            return callGeminiModel(apiKey, recovered, userText, history);
                        }
                    }
                }
            } catch (Exception ignored) {
            }
        }
        return first;
    }

    private GeminiResult callGeminiModel(String apiKey, String model, String userText, List<ChatMessage> history) {
        try {
            AetherisStore store = AetherisStore.get(appContext);
            List<AppGroup> groups = store.getAppGroups();
            StringBuilder summary = new StringBuilder();
            for (AppGroup g : groups) {
                if (summary.length() > 0) summary.append("; ");
                summary.append(g.name).append(" (limit ").append(g.thresholdMinutes)
                        .append("m, apps: ").append(g.appLabels.values()).append(")");
            }
            String strictness = store.getStrictness();
            boolean focusActive = store.isFocusSessionActive() && "focus".equals(store.getFocusPhase());
            int maxDaily = store.getMaxDailyPassesPerTarget();
            int cooldown = store.getPassCooldownMinutes();
            DayStats today = store.getTodayStats();

            TargetMatch detected = findTargetMatch(userText.toLowerCase(Locale.US));
            String passStatus = "";
            if (detected != null) {
                AetherisStore.PassHistoryRecord h = store.getPassHistory(detected.passKey);
                long minsAgo = h.lastGrantedAtMs > 0 ? (System.currentTimeMillis() - h.lastGrantedAtMs) / 60_000L : -1;
                passStatus = "Target '" + detected.label + "' status: " + h.countToday + "/" + maxDaily
                        + " passes used today"
                        + (minsAgo >= 0 ? (", last pass was " + minsAgo + " min ago (cooldown " + cooldown + "m), last reason was '" + h.lastReasonNormalized + "'") : ", no passes used today")
                        + ".";
            }

            String systemPrompt = "You are Aetheris, a calm, sharp, emotionally intelligent focus companion inside an Android app blocker. "
                    + "Speak like a thoughtful, honest human friend — clear, natural, direct, zero robotic phrasing, zero gibberish, never preachy. "
                    + "User's name: " + store.getProfile().getFirstName() + ". "
                    + "Strictness: " + strictness + " (gentle=supportive; balanced=thoughtful gatekeeper; firm=strict accountability). "
                    + "Focus Pomodoro active right now: " + focusActive + ". "
                    + "Today: " + today.holdsKept + " holds kept, " + today.passesGranted + " passes granted. "
                    + "User's App Groups: " + (summary.length() == 0 ? "none created yet" : summary) + ". "
                    + passStatus + "\n"
                    + "Gatekeeper rules:\n"
                    + "1. Understand the full conversation naturally. Answer general questions cleanly and helpfully too.\n"
                    + "2. If they want to open a guarded app/group because they are bored, resting, doomscrolling, or procrastinating -> decision='hold'. Give warm, honest pushback + a specific offline break idea.\n"
                    + "3. If they just say 'urgent' or 'important' with NO real details, or repeat an old excuse -> decision='negotiate' or 'hold'. Ask one sharp follow-up question.\n"
                    + "4. Only grant decision='pass' (minutes 5-30; honor the user's exact requested duration when justified, capped at 30) when they give a genuine, concrete, specific task AND haven't exceeded their daily cap or cooldown. Always map an app name (like WhatsApp) to the group it belongs to.\n"
                    + "Return ONLY a valid JSON object matching:\n"
                    + "{\"decision\":\"hold|pass|negotiate|none\",\"targetName\":\"\",\"minutes\":0,\"offlineSuggestion\":\"\",\"reply\":\"Your natural clear reply in 1-3 short sentences\"}";

            JsonObject payload = new JsonObject();
            JsonObject sys = new JsonObject();
            JsonArray sysParts = new JsonArray();
            JsonObject sp = new JsonObject();
            sp.addProperty("text", systemPrompt);
            sysParts.add(sp);
            sys.add("parts", sysParts);
            payload.add("system_instruction", sys);

            // Real multi-turn conversation history (last 10 turns before current)
            JsonArray contents = new JsonArray();
            int start = Math.max(0, history.size() - 10);
            for (int i = start; i < history.size(); i++) {
                ChatMessage cm = history.get(i);
                if (cm.text == null || cm.text.trim().isEmpty()) continue;
                JsonObject turn = new JsonObject();
                turn.addProperty("role", ChatMessage.ROLE_USER.equals(cm.role) ? "user" : "model");
                JsonArray tp = new JsonArray();
                JsonObject tpo = new JsonObject();
                tpo.addProperty("text", cm.text);
                tp.add(tpo);
                turn.add("parts", tp);
                contents.add(turn);
            }
            // Ensure current user message is at the end (avoid duplicating if already appended)
            if (history.isEmpty() || !userText.equals(history.get(history.size() - 1).text)
                    || !ChatMessage.ROLE_USER.equals(history.get(history.size() - 1).role)) {
                JsonObject cur = new JsonObject();
                cur.addProperty("role", "user");
                JsonArray cp = new JsonArray();
                JsonObject cpo = new JsonObject();
                cpo.addProperty("text", userText);
                cp.add(cpo);
                cur.add("parts", cp);
                contents.add(cur);
            }
            payload.add("contents", contents);

            JsonObject genCfg = new JsonObject();
            genCfg.addProperty("responseMimeType", "application/json");
            genCfg.addProperty("temperature", 0.7);
            genCfg.addProperty("maxOutputTokens", 2048);

            // Structured schema guarantees complete valid JSON fields on Gemini 2.5 / 3.x models
            JsonObject schema = new JsonObject();
            schema.addProperty("type", "OBJECT");
            JsonObject props = new JsonObject();
            JsonObject pDec = new JsonObject();
            pDec.addProperty("type", "STRING");
            props.add("decision", pDec);
            JsonObject pTarget = new JsonObject();
            pTarget.addProperty("type", "STRING");
            props.add("targetName", pTarget);
            JsonObject pMins = new JsonObject();
            pMins.addProperty("type", "INTEGER");
            props.add("minutes", pMins);
            JsonObject pOff = new JsonObject();
            pOff.addProperty("type", "STRING");
            props.add("offlineSuggestion", pOff);
            JsonObject pReply = new JsonObject();
            pReply.addProperty("type", "STRING");
            props.add("reply", pReply);
            schema.add("properties", props);
            JsonArray reqFields = new JsonArray();
            reqFields.add("decision");
            reqFields.add("reply");
            schema.add("required", reqFields);
            genCfg.add("responseSchema", schema);
            payload.add("generationConfig", genCfg);

            String url = "https://generativelanguage.googleapis.com/v1beta/models/"
                    + model + ":generateContent?key=" + apiKey;

            Request req = new Request.Builder()
                    .url(url)
                    .post(RequestBody.create(gson.toJson(payload), JSON_TYPE))
                    .build();

            try (Response resp = client.newCall(req).execute()) {
                String body = resp.body() != null ? resp.body().string() : "";
                if (!resp.isSuccessful()) {
                    return new GeminiResult(null, extractGoogleError(resp.code(), body));
                }

                String rawText = extractReplyTextFromGeminiResponse(body);
                if (rawText == null || rawText.trim().isEmpty()) {
                    return new GeminiResult(null, "Empty response from " + model);
                }

                String cleaned = stripCodeFences(rawText.trim());
                JsonObject parsed = tryParseJsonObject(cleaned);

                // NEVER leak raw/truncated JSON into the chat bubble!
                if (parsed == null) {
                    if (cleaned.startsWith("{") || cleaned.contains("\"decision\"") || cleaned.contains("\"reply\"")) {
                        return new GeminiResult(null, "Truncated JSON from " + model + " (retrying/falling back cleanly).");
                    }
                    return new GeminiResult(ChatMessage.bot(cleaned), null);
                }

                String replyText = parsed.has("reply") && !parsed.get("reply").isJsonNull()
                        ? parsed.get("reply").getAsString().trim() : "";
                if (replyText.isEmpty()) {
                    if (cleaned.startsWith("{") || cleaned.contains("\"decision\"")) {
                        return new GeminiResult(null, "Incomplete reply from " + model);
                    }
                    return new GeminiResult(ChatMessage.bot(cleaned), null);
                }

                ChatMessage msg = ChatMessage.bot(replyText);
                String decision = parsed.has("decision") && !parsed.get("decision").isJsonNull()
                        ? parsed.get("decision").getAsString().trim() : "none";
                String targetName = parsed.has("targetName") && !parsed.get("targetName").isJsonNull()
                        ? parsed.get("targetName").getAsString().trim() : "";
                int mins = parsed.has("minutes") && !parsed.get("minutes").isJsonNull()
                        ? parsed.get("minutes").getAsInt() : 0;
                String offline = parsed.has("offlineSuggestion") && !parsed.get("offlineSuggestion").isJsonNull()
                        ? parsed.get("offlineSuggestion").getAsString().trim() : "";

                TargetMatch match = !targetName.isEmpty()
                        ? findTargetMatch(targetName.toLowerCase(Locale.US))
                        : detected;

                String pkg = match != null ? match.passKey : "";
                String friendly = match != null ? match.label : targetName;

                // Hard local guardrail: live Gemini CANNOT bypass daily cap, cooldown, or duplicate excuse!
                if ("pass".equalsIgnoreCase(decision) && !pkg.isEmpty()) {
                    AetherisStore.PassHistoryRecord hist = store.getPassHistory(pkg);
                    long elapsedMins = hist.lastGrantedAtMs > 0
                            ? (System.currentTimeMillis() - hist.lastGrantedAtMs) / 60_000L : 9999L;
                    if (hist.countToday >= maxDaily) {
                        msg.actionType = ChatMessage.ACTION_HOLD;
                        msg.text = "Daily pass limit reached (" + hist.countToday + "/" + maxDaily
                                + ") for " + friendly + ". Keeping it locked until tomorrow.";
                        msg.targetPackage = pkg;
                        msg.targetAppName = friendly;
                        return new GeminiResult(msg, null);
                    }
                    if (hist.lastGrantedAtMs > 0 && elapsedMins < cooldown) {
                        long left = Math.max(1, cooldown - elapsedMins);
                        msg.actionType = ChatMessage.ACTION_HOLD;
                        msg.text = "Cooldown active for " + friendly + " (" + left
                                + " min left). No back-to-back passes.";
                        msg.targetPackage = pkg;
                        msg.targetAppName = friendly;
                        return new GeminiResult(msg, null);
                    }
                    String norm = AetherisStore.normalizeReason(userText);
                    if (!hist.lastReasonNormalized.isEmpty() && isSimilarReason(norm, hist.lastReasonNormalized)) {
                        msg.actionType = ChatMessage.ACTION_HOLD;
                        msg.text = "You already used that same reason for " + friendly
                                + ". Keeping it held until a real new need comes up.";
                        msg.targetPackage = pkg;
                        msg.targetAppName = friendly;
                        return new GeminiResult(msg, null);
                    }

                    int requested = extractRequestedMinutes(userText.toLowerCase(Locale.US));
                    int chosen = requested > 0 ? requested : (mins > 0 ? mins : 10);
                    int safeMins = Math.max(5, Math.min(30, chosen));
                    long expiry = store.grantPass(pkg, safeMins);
                    store.recordPassJustification(pkg, userText);
                    msg.actionType = ChatMessage.ACTION_PASS;
                    msg.targetPackage = pkg;
                    msg.targetAppName = friendly;
                    msg.passMinutes = safeMins;
                    msg.passExpiryMillis = expiry;
                } else if ("hold".equalsIgnoreCase(decision)) {
                    msg.actionType = ChatMessage.ACTION_HOLD;
                    msg.targetPackage = pkg;
                    msg.targetAppName = friendly;
                    msg.offlineSuggestion = offline.isEmpty() ? randomOfflineIdea() : offline;
                } else if ("negotiate".equalsIgnoreCase(decision)) {
                    msg.actionType = ChatMessage.ACTION_NEGOTIATE;
                    msg.targetPackage = pkg;
                    msg.targetAppName = friendly;
                    msg.offlineSuggestion = offline.isEmpty() ? randomOfflineIdea() : offline;
                }
                return new GeminiResult(msg, null);
            }
        } catch (IOException e) {
            return new GeminiResult(null, "Network error: " + e.getMessage());
        } catch (Exception e) {
            return new GeminiResult(null, "Parse error: " + e.getMessage());
        }
    }

    /** Safely extracts non-thought text across all parts (fixes gemini-2.5+ thinking parts!). */
    private String extractReplyTextFromGeminiResponse(String jsonBody) {
        try {
            JsonObject root = JsonParser.parseString(jsonBody).getAsJsonObject();
            JsonArray candidates = root.getAsJsonArray("candidates");
            if (candidates == null || candidates.size() == 0) return null;
            JsonObject content = candidates.get(0).getAsJsonObject().getAsJsonObject("content");
            if (content == null || !content.has("parts")) return null;
            JsonArray parts = content.getAsJsonArray("parts");
            StringBuilder sb = new StringBuilder();
            for (JsonElement el : parts) {
                JsonObject part = el.getAsJsonObject();
                // Skip internal reasoning/thought parts emitted by newer Gemini models
                if (part.has("thought") && part.get("thought").getAsBoolean()) continue;
                if (part.has("text")) {
                    sb.append(part.get("text").getAsString());
                }
            }
            return sb.toString();
        } catch (Exception e) {
            return null;
        }
    }

    private String stripCodeFences(String raw) {
        String s = raw.trim();
        if (s.startsWith("```")) {
            int firstNewline = s.indexOf('\n');
            if (firstNewline > 0) s = s.substring(firstNewline + 1);
            if (s.endsWith("```")) s = s.substring(0, s.length() - 3);
        }
        return s.trim();
    }

    private JsonObject tryParseJsonObject(String raw) {
        try {
            int start = raw.indexOf('{');
            int end = raw.lastIndexOf('}');
            if (start >= 0 && end > start) {
                return JsonParser.parseString(raw.substring(start, end + 1)).getAsJsonObject();
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    // --- Crisp offline fallback (used only when no Gemini key or network is unavailable) ---
    private ChatMessage buildLocalReply(String rawText) {
        AetherisStore store = AetherisStore.get(appContext);
        String text = rawText == null ? "" : rawText.trim();
        String lower = text.toLowerCase(Locale.US);
        String name = store.getProfile().getFirstName();
        String strictness = store.getStrictness();
        boolean isFirm = AetherisStore.STRICTNESS_FIRM.equals(strictness);
        boolean isGentle = AetherisStore.STRICTNESS_GENTLE.equals(strictness);
        boolean focusActive = store.isFocusSessionActive() && "focus".equals(store.getFocusPhase());

        if (containsAny(lower, "recap", "weekly", "stats", "progress", "summary")) {
            List<DayStats> week = store.getLast7DaysStats();
            int holds = 0, passes = 0, focus = 0, reclaimed = 0;
            for (DayStats d : week) {
                holds += d.holdsKept;
                passes += d.passesGranted;
                focus += d.focusSessions;
                reclaimed += d.reclaimedMinutes;
            }
            ChatMessage m = ChatMessage.bot("Last 7 days: " + holds + " holds kept, " + passes
                    + " passes used, " + focus + " focus blocks, " + FormatUtil.formatMinutesLong(reclaimed) + " reclaimed.");
            m.actionType = ChatMessage.ACTION_RECAP;
            return m;
        }

        if (containsAny(lower, "thanks", "thank you", "skip it", "i'll skip", "nevermind", "never mind")) {
            lastWasNegotiation = false;
            return ChatMessage.bot("Nice call, " + name + ". Enjoy the quiet break.");
        }

        TargetMatch match = findTargetMatch(lower);
        boolean hasReason = containsAny(lower,
                "urgent", "important", "mom", "dad", "family", "boss", "doctor", "work", "client",
                "reply", "message", "call", "lecture", "assignment", "research", "pdf", "notes",
                "ticket", "flight", "map", "directions", "otp", "bank", "payment", "exam", "deadline",
                "class", "project", "meeting", "email", "submit", "upload", "homework", "code");
        boolean mentionsBoredom = containsAny(lower,
                "bored", "boring", "scroll", "doomscroll", "doom scroll", "kill time", "break",
                "reels", "shorts", "memes", "feed", "procrastinat", "rest", "play");

        if (match == null && lastWasNegotiation && !lastTargetKey.isEmpty() && (hasReason || mentionsBoredom || countMeaningfulWords(lower) >= 3)) {
            match = new TargetMatch(lastTargetKey, lastTargetLabel);
        }

        if (match != null) {
            AetherisStore.PassHistoryRecord hist = store.getPassHistory(match.passKey);
            int maxDaily = store.getMaxDailyPassesPerTarget();
            int cooldown = store.getPassCooldownMinutes();
            long elapsed = hist.lastGrantedAtMs > 0 ? (System.currentTimeMillis() - hist.lastGrantedAtMs) / 60_000L : 9999L;

            if (hist.countToday >= maxDaily) {
                ChatMessage m = ChatMessage.bot("Daily limit reached (" + hist.countToday + "/" + maxDaily + ") for " + match.label + ". Locked until tomorrow.");
                m.actionType = ChatMessage.ACTION_HOLD;
                m.targetPackage = match.passKey;
                m.targetAppName = match.label;
                return m;
            }
            if (hist.lastGrantedAtMs > 0 && elapsed < cooldown) {
                ChatMessage m = ChatMessage.bot("Cooldown active for " + match.label + " (" + Math.max(1, cooldown - elapsed) + " min left).");
                m.actionType = ChatMessage.ACTION_HOLD;
                m.targetPackage = match.passKey;
                m.targetAppName = match.label;
                return m;
            }
            String norm = AetherisStore.normalizeReason(text);
            if (!hist.lastReasonNormalized.isEmpty() && isSimilarReason(norm, hist.lastReasonNormalized)) {
                ChatMessage m = ChatMessage.bot("You already used that exact excuse for " + match.label + ". Keeping it held.");
                m.actionType = ChatMessage.ACTION_HOLD;
                m.targetPackage = match.passKey;
                m.targetAppName = match.label;
                return m;
            }
        }

        if (mentionsBoredom) {
            String t = match != null ? match.label : "that app";
            ChatMessage m = ChatMessage.bot("Holding " + t + " — scrolling won't recharge you. " + randomOfflineIdea());
            m.actionType = ChatMessage.ACTION_HOLD;
            m.targetPackage = match != null ? match.passKey : "";
            m.targetAppName = t;
            return m;
        }

        if (match != null && hasReason) {
            boolean concrete = containsAny(lower,
                    "mom", "dad", "doctor", "boss", "client", "pdf", "notes", "assignment",
                    "homework", "lecture", "project", "meeting", "otp", "bank", "payment",
                    "ticket", "flight", "map", "submit", "upload", "exam", "email", "code");
            if (!concrete && !isGentle) {
                lastTargetKey = match.passKey;
                lastTargetLabel = match.label;
                lastWasNegotiation = true;
                ChatMessage m = ChatMessage.bot("Saying \"urgent\" alone isn't enough — what specific task do you need inside " + match.label + "?");
                m.actionType = ChatMessage.ACTION_NEGOTIATE;
                m.targetPackage = match.passKey;
                m.targetAppName = match.label;
                return m;
            }
            int mins = isFirm ? (focusActive ? 5 : 8) : (isGentle ? 12 : 10);
            int req = extractRequestedMinutes(lower);
            if (req > 0) mins = Math.max(5, Math.min(isFirm ? 8 : 15, req));
            long exp = store.grantPass(match.passKey, mins);
            store.recordPassJustification(match.passKey, text);
            lastWasNegotiation = false;
            ChatMessage m = ChatMessage.bot("Unlocked " + match.label + " for " + mins + " minutes. Handle that task and step back out.");
            m.actionType = ChatMessage.ACTION_PASS;
            m.targetPackage = match.passKey;
            m.targetAppName = match.label;
            m.passMinutes = mins;
            m.passExpiryMillis = exp;
            return m;
        }

        if (match != null) {
            lastTargetKey = match.passKey;
            lastTargetLabel = match.label;
            lastWasNegotiation = true;
            ChatMessage m = ChatMessage.bot("What specifically do you need inside " + match.label + " right now?");
            m.actionType = ChatMessage.ACTION_NEGOTIATE;
            m.targetPackage = match.passKey;
            m.targetAppName = match.label;
            return m;
        }

        return ChatMessage.bot("Hey " + name + " — tell me which app or group you need and why, or say \"weekly recap\".");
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
        setA.retainAll(setB);
        int minLen = Math.min(a.split(" ").length, b.split(" ").length);
        return minLen >= 2 && (setA.size() / (float) minLen) >= 0.75f;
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
            }
        }
        for (GuardedApp app : AetherisStore.get(appContext).getFlattenedGuardedApps()) {
            if (app.label != null && q.contains(app.label.toLowerCase(Locale.US))) {
                return new TargetMatch(app.packageName, app.label);
            }
        }
        return null;
    }

    private int extractRequestedMinutes(String lower) {
        Matcher m = MINUTES_PATTERN.matcher(lower);
        if (m.find()) {
            try { return Integer.parseInt(m.group(1)); } catch (NumberFormatException ignored) {}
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
        Integer prev = lastPickedIndex.get("offline");
        int idx = random.nextInt(OFFLINE_BREAK_IDEAS.length);
        if (prev != null && idx == prev) idx = (idx + 1) % OFFLINE_BREAK_IDEAS.length;
        lastPickedIndex.put("offline", idx);
        return OFFLINE_BREAK_IDEAS[idx];
    }

    public void shutdown() {
        executor.shutdownNow();
    }
}
