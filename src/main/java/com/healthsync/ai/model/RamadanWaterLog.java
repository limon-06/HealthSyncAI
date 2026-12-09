package com.healthsync.ai.model;

import com.healthsync.ai.storage.Storable;

/** One user's water cups per Ramadan time slot for one day. */
public final class RamadanWaterLog implements Storable {
    private final String username;
    private final String date;
    private int iftar;
    private int taraweeh;
    private int beforeSleep;
    private int sehri;

    public RamadanWaterLog(String username, String date, int iftar, int taraweeh, int beforeSleep, int sehri) {
        if (username == null || username.isBlank() || date == null || date.isBlank()) {
            throw new IllegalArgumentException("Username and date are required for Ramadan water.");
        }
        this.username = username;
        this.date = date;
        this.iftar = valid(iftar);
        this.taraweeh = valid(taraweeh);
        this.beforeSleep = valid(beforeSleep);
        this.sehri = valid(sehri);
    }

    public static RamadanWaterLog fromFields(String[] fields) {
        if (fields == null || fields.length != 6) {
            throw new IllegalArgumentException("Invalid Ramadan water record.");
        }
        return new RamadanWaterLog(fields[0], fields[1], Integer.parseInt(fields[2]), Integer.parseInt(fields[3]),
                Integer.parseInt(fields[4]), Integer.parseInt(fields[5]));
    }

    private static int valid(int cups) {
        if (cups < 0 || cups > 10_000) throw new IllegalArgumentException("Water cups must be between 0 and 10000.");
        return cups;
    }

    public static String normalizeSlot(String slot) {
        if (slot == null) throw new IllegalArgumentException("Choose a Ramadan water slot.");
        return switch (slot.trim().toLowerCase(java.util.Locale.ROOT)) {
            case "iftar" -> "iftar";
            case "taraweeh" -> "taraweeh";
            case "beforesleep" -> "beforeSleep";
            case "sehri" -> "sehri";
            default -> throw new IllegalArgumentException("Choose Iftar, Taraweeh, Before sleep or Sehri.");
        };
    }

    public void addCup(String slot) {
        switch (normalizeSlot(slot)) {
            case "iftar" -> iftar = valid(iftar + 1);
            case "taraweeh" -> taraweeh = valid(taraweeh + 1);
            case "beforeSleep" -> beforeSleep = valid(beforeSleep + 1);
            case "sehri" -> sehri = valid(sehri + 1);
            default -> throw new IllegalArgumentException("Choose a Ramadan water slot.");
        }
    }

    public int cupsFor(String slot) {
        return switch (normalizeSlot(slot)) {
            case "iftar" -> iftar;
            case "taraweeh" -> taraweeh;
            case "beforeSleep" -> beforeSleep;
            case "sehri" -> sehri;
            default -> 0;
        };
    }

    public int getIftar() { return iftar; }
    public int getTaraweeh() { return taraweeh; }
    public int getBeforeSleep() { return beforeSleep; }
    public int getSehri() { return sehri; }
    public int getTotal() { return iftar + taraweeh + beforeSleep + sehri; }
    public String getUsername() { return username; }
    public String getDate() { return date; }

    /** Logical compound key; the stored columns remain username|date|... */
    @Override
    public String getKey() { return username + "_" + date; }

    @Override
    public String[] toFields() {
        return new String[]{username, date, String.valueOf(iftar), String.valueOf(taraweeh),
                String.valueOf(beforeSleep), String.valueOf(sehri)};
    }
}
