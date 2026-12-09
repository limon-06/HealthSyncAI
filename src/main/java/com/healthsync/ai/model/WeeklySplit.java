package com.healthsync.ai.model;

import com.healthsync.ai.storage.Storable;

import java.util.List;

/** What the user trains on each day of the week (Sunday = index 0). "Rest" means a rest day. */
public class WeeklySplit implements Storable {
    public static final List<String> DAY_NAMES =
            List.of("Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday");
    public static final List<String> OPTIONS =
            List.of("Rest", "Chest", "Back", "Legs", "Shoulders", "Arms", "Core", "Cardio", "Full Body");
    /** Starting split for a new user (Sunday and Thursday are rest days). */
    public static final String[] DEFAULT = {"Rest", "Legs", "Chest", "Back", "Rest", "Shoulders", "Cardio"};

    private final String username;
    private final String[] days = new String[7];

    public WeeklySplit(String username) {
        this(username, DEFAULT);
    }

    public WeeklySplit(String username, String[] days) {
        if (days == null || days.length != 7) throw new IllegalArgumentException("A weekly split needs 7 days.");
        this.username = username;
        for (int i = 0; i < 7; i++) {
            if (!OPTIONS.contains(days[i])) throw new IllegalArgumentException("Unknown workout day: " + days[i]);
            this.days[i] = days[i];
        }
    }

    public static WeeklySplit fromFields(String[] f) {
        String[] d = new String[7];
        System.arraycopy(f, 1, d, 0, 7);
        return new WeeklySplit(f[0], d);
    }

    public String getUsername() { return username; }
    public String[] getDays() { return days.clone(); }

    /** index: Sunday = 0 ... Saturday = 6 */
    public String get(int index) { return days[index]; }

    public boolean isRestDay(int index) { return "Rest".equals(days[index]); }

    @Override public String getKey() { return username; }

    @Override
    public String[] toFields() {
        String[] f = new String[8];
        f[0] = username;
        System.arraycopy(days, 0, f, 1, 7);
        return f;
    }
}
