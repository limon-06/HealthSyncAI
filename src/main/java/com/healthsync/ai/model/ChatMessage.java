package com.healthsync.ai.model;

import com.healthsync.ai.storage.Storable;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

/** One chat bubble. role is "user" or "model"; source identifies the local reply type. */
public class ChatMessage implements Storable {
    private final String id;
    private final String username;
    private final String date;     // yyyy-MM-dd
    private final String role;
    private final String text;
    private final String source;

    public ChatMessage(String username, String role, String text, String source) {
        this(System.currentTimeMillis() + "-" + UUID.randomUUID().toString().substring(0, 4),
                username, LocalDate.now(ZoneId.of("Asia/Dhaka")).toString(), role, text, source);
    }

    public ChatMessage(String id, String username, String date, String role, String text, String source) {
        if (!role.equals("user") && !role.equals("model")) throw new IllegalArgumentException("Bad chat role.");
        this.id = id;
        this.username = username;
        this.date = date;
        this.role = role;
        this.text = text == null ? "" : text;
        this.source = source == null ? "" : source;
    }

    public static ChatMessage fromFields(String[] f) {
        return new ChatMessage(f[0], f[1], f[2], f[3], f[4], f.length > 5 ? f[5] : "");
    }

    public String getId() { return id; }
    public String getUsername() { return username; }
    public String getDate() { return date; }
    public String getRole() { return role; }
    public String getText() { return text; }
    public String getSource() { return source; }

    @Override public String getKey() { return id; }

    @Override
    public String[] toFields() {
        return new String[]{id, username, date, role, text, source};
    }
}
