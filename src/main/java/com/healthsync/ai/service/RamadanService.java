package com.healthsync.ai.service;

import com.healthsync.ai.model.RamadanSettings;
import com.healthsync.ai.storage.TextFileStore;

import java.io.IOException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

/** Loads Ramadan settings and calculates the current day and manually entered time phases. */
public final class RamadanService {
    public static final ZoneId TIME_ZONE = ZoneId.of("Asia/Dhaka");
    private static final String FILE = "ramadan.txt";

    public enum Phase { DISABLED, BEFORE_START, BEFORE_SEHRI, FASTING, EVENING, ENDED }

    public record DayStatus(int dayNumber, long daysUntilStart, boolean ended) { }
    public record PhaseState(Phase phase, long secondsToNext, String label) { }

    private final TextFileStore store;

    public RamadanService(TextFileStore store) {
        this.store = store;
    }

    public RamadanSettings get(String username) throws IOException {
        Optional<String[]> row = store.findByKey(FILE, username);
        return row.map(RamadanSettings::fromFields)
                .orElseGet(() -> new RamadanSettings(username, false, null, null, null, false));
    }

    public synchronized void save(RamadanSettings settings) throws IOException {
        if (!store.update(FILE, settings)) store.append(FILE, settings);
    }

    public DayStatus dayNumber(RamadanSettings settings, LocalDate today) {
        if (!settings.isEnabled()) return new DayStatus(0, 0, false);
        long daysUntil = ChronoUnit.DAYS.between(today, settings.getStartDate());
        if (daysUntil > 0) return new DayStatus(0, daysUntil, false);
        long elapsed = ChronoUnit.DAYS.between(settings.getStartDate(), today);
        if (elapsed >= 30) return new DayStatus(0, 0, true);
        return new DayStatus(Math.toIntExact(elapsed + 1), 0, false);
    }

    public boolean isActive(String username, LocalDate today) throws IOException {
        RamadanSettings settings = get(username);
        DayStatus day = dayNumber(settings, today);
        return day.dayNumber() > 0 && !day.ended();
    }

    public boolean isEnabledForMode(String username, LocalDate today) throws IOException {
        RamadanSettings settings = get(username);
        DayStatus day = dayNumber(settings, today);
        return settings.isEnabled() && !day.ended();
    }

    public PhaseState state(RamadanSettings settings, ZonedDateTime now) {
        if (!settings.isEnabled()) return new PhaseState(Phase.DISABLED, 0, "");
        ZonedDateTime dhakaNow = now.withZoneSameInstant(TIME_ZONE);
        DayStatus day = dayNumber(settings, dhakaNow.toLocalDate());
        if (day.daysUntilStart() > 0) return new PhaseState(Phase.BEFORE_START, 0, "");
        if (day.ended()) return new PhaseState(Phase.ENDED, 0, "");

        LocalDate date = dhakaNow.toLocalDate();
        LocalTime time = dhakaNow.toLocalTime();
        LocalDate eventDate;
        LocalTime eventTime;
        Phase phase;
        String label;
        if (time.isBefore(settings.getSehriTime())) {
            phase = Phase.BEFORE_SEHRI;
            label = "Sehri ends in";
            eventDate = date;
            eventTime = settings.getSehriTime();
        } else if (time.isBefore(settings.getIftarTime())) {
            phase = Phase.FASTING;
            label = "Iftar in";
            eventDate = date;
            eventTime = settings.getIftarTime();
        } else {
            phase = Phase.EVENING;
            label = "Sehri ends in";
            eventDate = date.plusDays(1);
            eventTime = settings.getSehriTime();
        }
        ZonedDateTime nextEvent = eventDate.atTime(eventTime).atZone(TIME_ZONE);
        long seconds = Math.max(0, Duration.between(dhakaNow, nextEvent).getSeconds());
        return new PhaseState(phase, seconds, label);
    }

    public double fastingHours(RamadanSettings settings) {
        if (settings.getSehriTime() == null || settings.getIftarTime() == null) return 0;
        return Duration.between(settings.getSehriTime(), settings.getIftarTime()).toMinutes() / 60.0;
    }
}
