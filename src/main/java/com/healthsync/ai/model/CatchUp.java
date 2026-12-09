package com.healthsync.ai.model;

import com.healthsync.ai.storage.Storable;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** A missed workout task that can be completed later in the same week. */
public class CatchUp implements Storable {
    public static final String PENDING = "PENDING";
    public static final String DONE = "DONE";
    public static final String EXPIRED = "EXPIRED";
    private static final List<String> STATUSES = List.of(PENDING, DONE, EXPIRED);

    private final String id;
    private final String username;
    private final LocalDate weekStart;
    private final LocalDate originalDate;
    private final String exercise;
    private String status;

    public CatchUp(String username, LocalDate weekStart, LocalDate originalDate, String exercise) {
        this(UUID.randomUUID().toString(), username, weekStart, originalDate, exercise, PENDING);
    }

    public CatchUp(String id, String username, LocalDate weekStart, LocalDate originalDate,
                   String exercise, String status) {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("Catch-up ID is required.");
        if (username == null || username.isBlank()) throw new IllegalArgumentException("Username is required.");
        if (weekStart == null || originalDate == null) throw new IllegalArgumentException("Catch-up dates are required.");
        if (exercise == null || exercise.isBlank()) throw new IllegalArgumentException("Catch-up exercise is required.");
        this.id = id;
        this.username = username;
        this.weekStart = weekStart;
        this.originalDate = originalDate;
        this.exercise = exercise.trim();
        setStatus(status);
    }

    public static CatchUp fromFields(String[] fields) {
        return new CatchUp(fields[0], fields[1], LocalDate.parse(fields[2]), LocalDate.parse(fields[3]),
                fields[4], fields[5]);
    }

    public String getId() { return id; }
    public String getUsername() { return username; }
    public LocalDate getWeekStart() { return weekStart; }
    public LocalDate getOriginalDate() { return originalDate; }
    public String getExercise() { return exercise; }
    public String getStatus() { return status; }

    public void setStatus(String status) {
        if (!STATUSES.contains(status)) throw new IllegalArgumentException("Unknown catch-up status.");
        this.status = status;
    }

    @Override public String getKey() { return id; }

    @Override
    public String[] toFields() {
        return new String[]{id, username, weekStart.toString(), originalDate.toString(), exercise, status};
    }
}
