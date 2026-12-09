package com.healthsync.ai.service;

import com.healthsync.ai.storage.Storable;
import com.healthsync.ai.storage.TextFileStore;

import java.io.IOException;
import java.util.Optional;

/** Per-user numeric goal overrides set through chat. */
public final class GoalService {
    private static final String FILE = "chat-goals.txt";
    private final TextFileStore store;

    public GoalService(TextFileStore store) {
        this.store = store;
    }

    public record GoalChange(Double previousOverride, double newValue) { }

    public double value(String username, String type, double profileValue) throws IOException {
        return override(username, type).orElse(profileValue);
    }

    public Optional<Double> override(String username, String type) throws IOException {
        int index = index(type);
        String[] row = store.findByKey(FILE, username).orElse(null);
        if (row == null || row.length <= index + 1 || row[index + 1].isBlank()) return Optional.empty();
        try {
            return Optional.of(Double.parseDouble(row[index + 1]));
        } catch (NumberFormatException e) {
            throw new IOException("Saved goal data is invalid.", e);
        }
    }

    public synchronized GoalChange set(String username, String type, Double value) throws IOException {
        int index = index(type);
        if (value != null) validate(type, value);

        String[] existing = store.findByKey(FILE, username).orElse(null);
        String[] fields = existing == null
                ? new String[]{username, "", "", "", ""}
                : new String[]{username, existing[1], existing[2], existing[3], existing[4]};
        Double previous = fields[index + 1].isBlank() ? null : Double.parseDouble(fields[index + 1]);
        fields[index + 1] = value == null ? "" : format(value);

        if (allBlank(fields)) {
            if (existing != null) store.delete(FILE, username);
        } else {
            StoredGoals goals = new StoredGoals(fields);
            if (!store.update(FILE, goals)) store.append(FILE, goals);
        }
        return new GoalChange(previous, value == null ? 0 : value);
    }

    private static int index(String type) {
        return switch (type) {
            case "calories" -> 0;
            case "waterCups" -> 1;
            case "sleepHours" -> 2;
            case "workoutMinutes" -> 3;
            default -> throw new IllegalArgumentException("Unknown goal type.");
        };
    }

    private static void validate(String type, double value) {
        double min = switch (type) {
            case "calories" -> 800;
            case "waterCups" -> 1;
            case "sleepHours" -> 4;
            case "workoutMinutes" -> 5;
            default -> throw new IllegalArgumentException("Unknown goal type.");
        };
        double max = switch (type) {
            case "calories" -> 6000;
            case "waterCups" -> 30;
            case "sleepHours" -> 12;
            case "workoutMinutes" -> 300;
            default -> throw new IllegalArgumentException("Unknown goal type.");
        };
        if (!Double.isFinite(value) || value < min || value > max
                || (!type.equals("sleepHours") && value != Math.rint(value))) {
            throw new IllegalArgumentException(type + " goal must be between " + min + " and " + max + ".");
        }
    }

    private static boolean allBlank(String[] fields) {
        for (int i = 1; i < fields.length; i++) if (!fields[i].isBlank()) return false;
        return true;
    }

    private static String format(double value) {
        return value == Math.rint(value) ? String.valueOf((long) value) : String.valueOf(value);
    }

    private record StoredGoals(String[] fields) implements Storable {
        @Override public String getKey() { return fields[0]; }
        @Override public String[] toFields() { return fields.clone(); }
    }
}
