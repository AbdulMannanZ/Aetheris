package com.aetheris.app.model;

import java.util.UUID;

public class ChatMessage {
    public static final String ROLE_BOT = "bot";
    public static final String ROLE_USER = "user";

    public static final String ACTION_NONE = "none";
    public static final String ACTION_HOLD = "hold";
    public static final String ACTION_PASS = "pass";
    public static final String ACTION_NEGOTIATE = "negotiate";
    public static final String ACTION_RECAP = "recap";

    public String id;
    public String role;
    public String text;
    public long timestamp;

    // Optional rich card metadata attached to bot responses
    public String actionType = ACTION_NONE;
    public String targetPackage = "";
    public String targetAppName = "";
    public int passMinutes = 0;
    public long passExpiryMillis = 0L;
    public String offlineSuggestion = "";
    public boolean actionResolved = false;
    public String resolvedLabel = "";

    public ChatMessage() {
        this.id = UUID.randomUUID().toString();
        this.timestamp = System.currentTimeMillis();
    }

    public static ChatMessage bot(String text) {
        ChatMessage m = new ChatMessage();
        m.role = ROLE_BOT;
        m.text = text;
        return m;
    }

    public static ChatMessage user(String text) {
        ChatMessage m = new ChatMessage();
        m.role = ROLE_USER;
        m.text = text;
        return m;
    }
}
