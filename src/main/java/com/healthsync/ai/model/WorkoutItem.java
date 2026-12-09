package com.healthsync.ai.model;

import com.healthsync.ai.storage.Storable;

import java.util.UUID;

/** One exercise in a user's workout plan for a day, with a "done" tick. */
public class WorkoutItem implements Storable {
    private final String id;
    private final String username;
    private final String date;       // yyyy-MM-dd
    private final String name;
    private final String group;      // Arms, Legs, Chest, Back, Shoulders, Core, Cardio...
    private final String setsReps;   // e.g. "3x12"
    private final String tips;
    private boolean done;

    public WorkoutItem(String username, String date, String name, String group, String setsReps, String tips) {
        this(UUID.randomUUID().toString().substring(0, 8), username, date, name, group, setsReps, tips, false);
    }

    public WorkoutItem(String id, String username, String date, String name, String group,
                       String setsReps, String tips, boolean done) {
        if (name == null || name.isBlank()) throw new IllegalArgumentException("Exercise name is required.");
        this.id = id;
        this.username = username;
        this.date = date;
        this.name = name.trim();
        this.group = group == null ? "" : group;
        this.setsReps = setsReps == null || setsReps.isBlank() ? "3x10" : setsReps.trim();
        this.tips = tips == null ? "" : tips;
        this.done = done;
    }

    public static WorkoutItem fromFields(String[] f) {
        return new WorkoutItem(f[0], f[1], f[2], f[3], f[4], f[5], f[7], Boolean.parseBoolean(f[6]));
    }

    public String getId() { return id; }
    public String getUsername() { return username; }
    public String getDate() { return date; }
    public String getName() { return name; }
    public String getGroup() { return group; }
    public String getSetsReps() { return setsReps; }
    public String getTips() { return tips; }
    public boolean isDone() { return done; }
    public void setDone(boolean done) { this.done = done; }

    @Override public String getKey() { return id; }

    @Override
    public String[] toFields() {
        return new String[]{id, username, date, name, group, setsReps, String.valueOf(done), tips};
    }
}
