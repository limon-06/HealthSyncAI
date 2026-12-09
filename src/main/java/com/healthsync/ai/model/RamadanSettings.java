package com.healthsync.ai.model;

import com.healthsync.ai.storage.Storable;

import java.time.LocalDate;
import java.time.LocalTime;

/** A user's manually entered Ramadan times and safety confirmation. */
public final class RamadanSettings implements Storable {
    private final String username;
    private final boolean enabled;
    private final LocalDate startDate;
    private final LocalTime sehriTime;
    private final LocalTime iftarTime;
    private final boolean confirmedSafety;

    public RamadanSettings(String username, boolean enabled, LocalDate startDate,
                           LocalTime sehriTime, LocalTime iftarTime, boolean confirmedSafety) {
        if (username == null || username.isBlank()) throw new IllegalArgumentException("Username is required.");
        if (enabled && startDate == null) throw new IllegalArgumentException("Choose a Ramadan start date.");
        if (enabled && (sehriTime == null || iftarTime == null)) {
            throw new IllegalArgumentException("Enter both Sehri and Iftar times.");
        }
        if (sehriTime != null && iftarTime != null && !iftarTime.isAfter(sehriTime)) {
            throw new IllegalArgumentException("Iftar time must be after Sehri time.");
        }
        if (enabled && !confirmedSafety) {
            throw new IllegalArgumentException("Please confirm the Ramadan safety information.");
        }
        this.username = username.trim();
        this.enabled = enabled;
        this.startDate = startDate;
        this.sehriTime = sehriTime;
        this.iftarTime = iftarTime;
        this.confirmedSafety = confirmedSafety;
    }

    public static RamadanSettings fromFields(String[] fields) {
        if (fields == null || fields.length != 6) {
            throw new IllegalArgumentException("Invalid Ramadan settings record.");
        }
        return new RamadanSettings(fields[0], parseBoolean(fields[1]), parseDate(fields[2]),
                parseTime(fields[3]), parseTime(fields[4]), parseBoolean(fields[5]));
    }

    private static boolean parseBoolean(String value) {
        if ("true".equalsIgnoreCase(value)) return true;
        if ("false".equalsIgnoreCase(value)) return false;
        throw new IllegalArgumentException("Invalid boolean in Ramadan settings.");
    }

    private static LocalDate parseDate(String value) {
        return value == null || value.isBlank() ? null : LocalDate.parse(value);
    }

    private static LocalTime parseTime(String value) {
        return value == null || value.isBlank() ? null : LocalTime.parse(value);
    }

    public String getUsername() { return username; }
    public boolean isEnabled() { return enabled; }
    public LocalDate getStartDate() { return startDate; }
    public LocalTime getSehriTime() { return sehriTime; }
    public LocalTime getIftarTime() { return iftarTime; }
    public boolean isConfirmedSafety() { return confirmedSafety; }

    @Override
    public String getKey() { return username; }

    @Override
    public String[] toFields() {
        return new String[]{username, String.valueOf(enabled), dateField(startDate), timeField(sehriTime),
                timeField(iftarTime), String.valueOf(confirmedSafety)};
    }

    private static String dateField(LocalDate date) { return date == null ? "" : date.toString(); }
    private static String timeField(LocalTime time) { return time == null ? "" : time.toString(); }
}
