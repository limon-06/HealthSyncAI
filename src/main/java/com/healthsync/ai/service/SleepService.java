package com.healthsync.ai.service;

import com.healthsync.ai.model.SleepEntry;
import com.healthsync.ai.model.SleepSchedule;
import com.healthsync.ai.storage.TextFileStore;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Sleep logs (sleep-logs.txt) and bedtime / wake-up schedules (sleep-schedule.txt). */
public class SleepService {
    private static final String LOGS = "sleep-logs.txt";
    private static final String SCHEDULES = "sleep-schedule.txt";
    private static final String RAMADAN_SEHRI_PREFIX = "ramadan-sehri-";
    private final TextFileStore store;
    private final ProgressService progress;

    public SleepService(TextFileStore store, ProgressService progress) {
        this.store = store;
        this.progress = progress;
    }

    // ---------- SLEEP LOGS ----------
    public synchronized SleepEntry log(SleepEntry entry) throws IOException {
        store.append(LOGS, entry);
        syncProgress(entry.getUsername(), entry.getDate());
        return entry;
    }

    /** Newest first. */
    public List<SleepEntry> recent(String username, int limit) throws IOException {
        List<SleepEntry> list = all(username);
        list.sort(Comparator.comparing(SleepEntry::getDate).reversed());
        return list.size() > limit ? new ArrayList<>(list.subList(0, limit)) : list;
    }

    public synchronized void delete(String username, String id) throws IOException {
        Optional<String[]> row = store.findByKey(LOGS, id);
        if (row.isEmpty() || !row.get()[1].equals(username)) throw new IllegalArgumentException("Sleep entry not found.");
        String date = row.get()[2];
        store.delete(LOGS, id);
        syncProgress(username, date);
    }

    /** Total hours slept on a day (all entries of that date added together). */
    public double hoursOn(String username, String date) throws IOException {
        double total = 0;
        for (SleepEntry e : all(username)) if (e.getDate().equals(date)) total += e.getDurationHours();
        return total;
    }

    private List<SleepEntry> all(String username) throws IOException {
        List<SleepEntry> list = new ArrayList<>();
        for (String[] row : store.readAll(LOGS)) if (row[1].equals(username)) list.add(SleepEntry.fromFields(row));
        return list;
    }

    private void syncProgress(String username, String date) throws IOException {
        double hours = hoursOn(username, date);
        progress.recordSleep(username, date, hours > 0 ? Math.round(hours * 100.0) / 100.0 : null);
    }

    // ---------- SCHEDULES ----------
    public List<SleepSchedule> schedules(String username) throws IOException {
        List<SleepSchedule> list = new ArrayList<>();
        for (String[] row : store.readAll(SCHEDULES)) if (row[1].equals(username)) list.add(SleepSchedule.fromFields(row));
        return list;
    }

    public static String ramadanSehriAlarmId(String username) {
        UUID id = UUID.nameUUIDFromBytes(("healthsync-ramadan-sehri:" + username)
                .getBytes(StandardCharsets.UTF_8));
        return RAMADAN_SEHRI_PREFIX + id;
    }

    public static boolean isRamadanSehriAlarm(String id, String username) {
        return username != null && ramadanSehriAlarmId(username).equals(id);
    }

    public static int sehriAlarmMinute(LocalTime sehriTime) {
        if (sehriTime == null) throw new IllegalArgumentException("Set your Sehri time first.");
        LocalTime alarmTime = sehriTime.minusMinutes(40);
        return alarmTime.getHour() * 60 + alarmTime.getMinute();
    }

    /** Saves the Sehri alarm as a recurring sleep schedule, updating the same record on later presses. */
    public synchronized SleepSchedule setRamadanSehriAlarm(String username, int wakeMinutes) throws IOException {
        SleepSchedule schedule = new SleepSchedule(ramadanSehriAlarmId(username), username,
                new LinkedHashSet<>(SleepSchedule.WEEK_CODES), null, wakeMinutes, false, true);
        saveSchedule(schedule);
        return schedule;
    }

    /** Adds a new schedule, or replaces the one with the same id. A day can only be in one schedule. */
    public synchronized void saveSchedule(SleepSchedule schedule) throws IOException {
        for (SleepSchedule other : schedules(schedule.getUsername())) {
            if (other.getId().equals(schedule.getId())) continue;
            if (isRamadanSehriAlarm(schedule.getId(), schedule.getUsername())
                    || isRamadanSehriAlarm(other.getId(), other.getUsername())) continue;
            for (String day : schedule.getDays()) {
                if (other.getDays().contains(day)) {
                    String full = SleepSchedule.WEEK_NAMES.get(SleepSchedule.WEEK_CODES.indexOf(day));
                    throw new IllegalArgumentException(full + " is already used by another schedule.");
                }
            }
        }
        if (!store.update(SCHEDULES, schedule)) store.append(SCHEDULES, schedule);
    }

    public synchronized void deleteSchedule(String username, String id) throws IOException {
        Optional<String[]> row = store.findByKey(SCHEDULES, id);
        if (row.isEmpty() || !row.get()[1].equals(username)) throw new IllegalArgumentException("Schedule not found.");
        store.delete(SCHEDULES, id);
    }
}
