package com.healthsync.ai.service;

import com.healthsync.ai.model.UserProfile;
import com.healthsync.ai.model.WeightLog;
import com.healthsync.ai.storage.TextFileStore;

import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Stores body-weight history and keeps the current profile weight in sync. */
public final class WeightLogService {
    private static final String FILE = "body-weights.txt";

    private final TextFileStore store;
    private final ProfileService profiles;

    public WeightLogService(TextFileStore store, ProfileService profiles) {
        this.store = store;
        this.profiles = profiles;
    }

    /** Saves or replaces one entry for the user and date, then updates the profile weight. */
    public synchronized WeightLog save(String username, LocalDate date, double kg) throws IOException {
        WeightLog existing = findForDate(username, date).orElse(null);
        WeightLog saved = new WeightLog(existing == null ? UUID.randomUUID().toString() : existing.getId(),
                username, date, kg);
        if (existing == null) store.append(FILE, saved);
        else store.update(FILE, saved);

        UserProfile profile = profiles.find(username).orElseGet(() -> new UserProfile(username));
        profile.setWeightKg(kg);
        profiles.save(profile);
        return saved;
    }

    /** Returns the newest entries first. */
    public List<WeightLog> recent(String username, int limit) throws IOException {
        List<WeightLog> logs = all(username);
        logs.sort(Comparator.comparing(WeightLog::getDate).reversed());
        return logs.size() > limit ? new ArrayList<>(logs.subList(0, limit)) : logs;
    }

    public List<WeightLog> between(String username, LocalDate start, LocalDate end) throws IOException {
        List<WeightLog> result = new ArrayList<>();
        for (WeightLog log : all(username)) {
            if (!log.getDate().isBefore(start) && !log.getDate().isAfter(end)) result.add(log);
        }
        result.sort(Comparator.comparing(WeightLog::getDate));
        return result;
    }

    private Optional<WeightLog> findForDate(String username, LocalDate date) throws IOException {
        for (WeightLog log : all(username)) {
            if (log.getDate().equals(date)) return Optional.of(log);
        }
        return Optional.empty();
    }

    private List<WeightLog> all(String username) throws IOException {
        List<WeightLog> result = new ArrayList<>();
        for (String[] row : store.readAll(FILE)) {
            if (row.length == 4 && row[1].equals(username)) result.add(WeightLog.fromFields(row));
        }
        return result;
    }
}
