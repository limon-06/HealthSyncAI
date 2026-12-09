package com.healthsync.ai.model;

import com.healthsync.ai.storage.Storable;

import java.time.LocalDate;
import java.util.UUID;

/** One user's body-weight entry for a calendar day. */
public final class WeightLog implements Storable {
    private final String id;
    private final String username;
    private final LocalDate date;
    private final double kg;

    public WeightLog(String id, String username, LocalDate date, double kg) {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("Weight log id is required.");
        if (username == null || username.isBlank()) throw new IllegalArgumentException("Username is required.");
        if (date == null) throw new IllegalArgumentException("Choose a date for the weight log.");
        if (!Double.isFinite(kg) || kg < 20 || kg > 300) {
            throw new IllegalArgumentException("Weight must be between 20 and 300 kg.");
        }
        this.id = id;
        this.username = username.trim();
        this.date = date;
        this.kg = kg;
    }

    public WeightLog(String username, LocalDate date, double kg) {
        this(UUID.randomUUID().toString(), username, date, kg);
    }

    public static WeightLog fromFields(String[] fields) {
        if (fields == null || fields.length != 4) {
            throw new IllegalArgumentException("Invalid body-weight record.");
        }
        return new WeightLog(fields[0], fields[1], LocalDate.parse(fields[2]), Double.parseDouble(fields[3]));
    }

    public String getId() { return id; }
    public String getUsername() { return username; }
    public LocalDate getDate() { return date; }
    public double getKg() { return kg; }

    @Override public String getKey() { return id; }

    @Override
    public String[] toFields() {
        return new String[]{id, username, date.toString(), Double.toString(kg)};
    }
}
