package com.healthsync.ai.model;

import com.healthsync.ai.storage.Storable;

/** Cups of water one user drank on one day. 1 cup = 250 ml. */
public class HydrationLog implements Storable {
    public static final double ML_PER_CUP = 250.0;

    private final String username;
    private final String date;     // yyyy-MM-dd
    private int cups;

    public HydrationLog(String username, String date, int cups) {
        this.username = username;
        this.date = date;
        setCups(cups);
    }

    public static String keyFor(String username, String date) { return username + "_" + date; }

    public static HydrationLog fromFields(String[] f) {
        return new HydrationLog(f[1], f[2], Integer.parseInt(f[3]));
    }

    public String getUsername() { return username; }
    public String getDate() { return date; }
    public int getCups() { return cups; }

    public void setCups(int cups) {
        this.cups = Math.max(0, Math.min(cups, 10_000));   // never negative, never silly-large
    }

    public double getLitres() { return cups * ML_PER_CUP / 1000.0; }

    @Override public String getKey() { return keyFor(username, date); }

    @Override
    public String[] toFields() {
        return new String[]{getKey(), username, date, String.valueOf(cups)};
    }
}
