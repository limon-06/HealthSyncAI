package com.healthsync.ai.service;

import com.healthsync.ai.model.WeeklySplit;
import com.healthsync.ai.model.WorkoutItem;
import com.healthsync.ai.storage.TextFileStore;

import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Workout plan items (workouts.txt) and the weekly split (weekly-split.txt). */
public class WorkoutService {
    private static final String ITEMS = "workouts.txt";
    private static final String SPLIT = "weekly-split.txt";
    private static final Pattern SET_COUNT = Pattern.compile("^(\\s*)(\\d+)(\\s*[xX]\\s*)");
    public static final String RAMADAN_TIP =
            "Best time: a light walk before iftar, or main workout 1-2 hours after iftar. Avoid hard training while fasting.";
    private final TextFileStore store;

    public WorkoutService(TextFileStore store) {
        this.store = store;
    }

    // ---------- WEEKLY SPLIT ----------
    /** The saved split, or the default one for a new user. */
    public WeeklySplit getSplit(String username) throws IOException {
        return store.findByKey(SPLIT, username).map(WeeklySplit::fromFields).orElseGet(() -> new WeeklySplit(username));
    }

    public synchronized void saveSplit(WeeklySplit split) throws IOException {
        if (!store.update(SPLIT, split)) store.append(SPLIT, split);
    }

    /** Sunday = 0 ... Saturday = 6 */
    public static int todayIndex() {
        return LocalDate.now(RamadanService.TIME_ZONE).getDayOfWeek().getValue() % 7;
    }

    /** Today's entry in the split (e.g. "Legs"), or null if today is a rest day. */
    public String todaysSplit(String username) throws IOException {
        String today = getSplit(username).get(todayIndex());
        return "Rest".equals(today) ? null : today;
    }

    public boolean isRestDay(String username) throws IOException {
        return getSplit(username).isRestDay(todayIndex());
    }

    public static boolean isRamadanStrengthDay(String split) {
        if (split == null) return false;
        return List.of("legs", "chest", "back").contains(split.trim().toLowerCase(Locale.ROOT));
    }

    /** Reduces a leading set count, while leaving exercise formats without a set count unchanged. */
    public static String reduceSetsForRamadan(String setsReps) {
        if (setsReps == null) return "";
        Matcher matcher = SET_COUNT.matcher(setsReps);
        if (!matcher.find()) return setsReps;
        int sets = Integer.parseInt(matcher.group(2));
        int reduced = Math.max(2, sets - 1);
        if (reduced == sets) return setsReps;
        return matcher.group(1) + reduced + matcher.group(3) + setsReps.substring(matcher.end());
    }

    // ---------- PLAN ITEMS ----------
    public List<WorkoutItem> itemsFor(String username, String date) throws IOException {
        List<WorkoutItem> list = new ArrayList<>();
        for (String[] row : store.readAll(ITEMS)) {
            if (row[1].equals(username) && row[2].equals(date)) list.add(WorkoutItem.fromFields(row));
        }
        return list;
    }

    public synchronized WorkoutItem add(WorkoutItem item) throws IOException {
        for (WorkoutItem existing : itemsFor(item.getUsername(), item.getDate())) {
            if (existing.getName().equalsIgnoreCase(item.getName())) {
                throw new IllegalArgumentException(item.getName() + " is already in today's plan.");
            }
        }
        store.append(ITEMS, item);
        return item;
    }

    public synchronized void setDone(String username, String id, boolean done) throws IOException {
        WorkoutItem item = find(username, id);
        item.setDone(done);
        store.update(ITEMS, item);
    }

    public synchronized void delete(String username, String id) throws IOException {
        find(username, id);
        store.delete(ITEMS, id);
    }

    private WorkoutItem find(String username, String id) throws IOException {
        Optional<String[]> row = store.findByKey(ITEMS, id);
        if (row.isEmpty() || !row.get()[1].equals(username)) throw new IllegalArgumentException("Exercise not found.");
        return WorkoutItem.fromFields(row.get());
    }
}
