package com.healthsync.ai.service;

import com.healthsync.ai.model.DailyProgress;
import com.healthsync.ai.storage.TextFileStore;
import com.healthsync.ai.util.Json;

import java.io.IOException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Keeps one record per day of the calories eaten, water drunk and hours slept (progress-history.txt),
 * so the Progress page can draw weekly and monthly graphs from real data.
 */
public class ProgressService {
    private static final String FILE = "progress-history.txt";
    public static final String TYPE_CALORIES = "kcal";
    public static final String TYPE_WATER = "water";
    public static final String TYPE_SLEEP = "sleep";

    private final TextFileStore store;

    public ProgressService(TextFileStore store) {
        this.store = store;
    }

    // ---------- SAVING (called by the Nutrition and Sleep services) ----------

    /** Saves a day's calories and water (latest totals). */
    public synchronized void recordNutrition(String username, String date, double calories, double waterLitres) throws IOException {
        DailyProgress day = loadDay(username, date);
        day.setCalories(calories);
        day.setWaterLitres(waterLitres);
        saveDay(day);
    }

    /** Saves the hours slept for a day (null clears it). */
    public synchronized void recordSleep(String username, String date, Double hours) throws IOException {
        DailyProgress day = loadDay(username, date);
        day.setSleepHours(hours);
        saveDay(day);
    }

    private DailyProgress loadDay(String username, String date) throws IOException {
        return store.findByKey(FILE, DailyProgress.keyFor(username, date))
                .map(DailyProgress::fromFields).orElseGet(() -> new DailyProgress(username, date));
    }

    private void saveDay(DailyProgress day) throws IOException {
        if (!store.update(FILE, day)) store.append(FILE, day);
    }

    // ---------- READING (called by the Progress page) ----------

    private Map<String, DailyProgress> loadAll(String username) throws IOException {
        Map<String, DailyProgress> map = new HashMap<>();
        for (String[] row : store.readAll(FILE)) {
            if (row.length >= 6 && row[1].equals(username)) map.put(row[2], DailyProgress.fromFields(row));
        }
        return map;
    }

    private static Double valueOf(DailyProgress d, String type) {
        if (d == null) return null;
        return switch (type) {
            case TYPE_CALORIES -> d.getCalories();
            case TYPE_WATER -> d.getWaterLitres();
            default -> d.getSleepHours();
        };
    }

    // ---------- STREAK + ACTIVITY CALENDAR ----------

    /**
     * Builds the data for the GitHub-style activity calendar and the logging streak.
     * Each day gets a level from 0 to 3: how many of food, water and sleep were logged that day.
     * The streak counts back from today (or from yesterday, if nothing is logged yet today).
     */
    public Map<String, Object> activityCalendar(String username, LocalDate today, int days) throws IOException {
        Map<String, DailyProgress> all = loadAll(username);
        List<Map<String, Object>> cells = new ArrayList<>();
        for (int i = days - 1; i >= 0; i--) {
            LocalDate date = today.minusDays(i);
            cells.add(Json.map("date", date.toString(), "level", levelOf(all.get(date.toString()))));
        }

        int current = 0;
        LocalDate day = levelOf(all.get(today.toString())) > 0 ? today : today.minusDays(1);
        while (levelOf(all.get(day.toString())) > 0) {
            current++;
            day = day.minusDays(1);
        }

        int best = 0, run = 0;
        List<String> dates = new ArrayList<>(all.keySet());
        dates.sort(null);
        LocalDate previous = null;
        for (String date : dates) {
            if (levelOf(all.get(date)) == 0) continue;
            LocalDate d = LocalDate.parse(date);
            run = previous != null && previous.plusDays(1).equals(d) ? run + 1 : 1;
            best = Math.max(best, run);
            previous = d;
        }

        int activeDays = 0;
        for (Map<String, Object> cell : cells) if ((Integer) cell.get("level") > 0) activeDays++;
        return Json.map("days", cells, "currentStreak", current, "bestStreak", Math.max(best, current),
                "activeDays", activeDays, "loggedToday", levelOf(all.get(today.toString())) > 0);
    }

    private static int levelOf(DailyProgress d) {
        if (d == null) return 0;
        int level = 0;
        if (d.getCalories() != null && d.getCalories() > 0) level++;
        if (d.getWaterLitres() != null && d.getWaterLitres() > 0) level++;
        if (d.getSleepHours() != null && d.getSleepHours() > 0) level++;
        return level;
    }

    /** The last `days` days (today included), oldest first. Days with no data have null values. */
    public List<DailyProgress> recentDays(String username, int days) throws IOException {
        Map<String, DailyProgress> all = loadAll(username);
        List<DailyProgress> list = new ArrayList<>();
        LocalDate today = LocalDate.now(RamadanService.TIME_ZONE);
        for (int i = days - 1; i >= 0; i--) {
            String d = today.minusDays(i).toString();
            list.add(all.getOrDefault(d, new DailyProgress(username, d)));
        }
        return list;
    }

    /** Value of one day, or null if nothing was logged. */
    public Double getValue(String username, LocalDate date, String type) throws IOException {
        return valueOf(loadDay(username, date.toString()), type);
    }

    /** Average per day for days firstDay..lastDay of a month, counting only days that have data (null if none). */
    private static Double average(Map<String, DailyProgress> all, YearMonth month, int firstDay, int lastDay, String type) {
        double total = 0;
        int days = 0;
        for (int d = firstDay; d <= lastDay; d++) {
            Double v = valueOf(all.get(month.atDay(d).toString()), type);
            if (v != null) { total += v; days++; }
        }
        return days == 0 ? null : total / days;
    }

    /** Everything the Progress page needs: weekly (Mon-Sun) and monthly (per week of this month) graphs for 3 types. */
    public Map<String, Object> report(String username, double calorieGoal, double waterGoalLitres, double sleepGoalHours) throws IOException {
        Map<String, DailyProgress> all = loadAll(username);
        LocalDate today = LocalDate.now(RamadanService.TIME_ZONE);
        LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        YearMonth month = YearMonth.from(today);
        int weekCount = (month.lengthOfMonth() + 6) / 7;

        List<String> weekLabels = new ArrayList<>();
        for (int i = 0; i < 7; i++) weekLabels.add(monday.plusDays(i).getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.ENGLISH));
        List<String> monthLabels = new ArrayList<>();
        for (int w = 0; w < weekCount; w++) monthLabels.add("Wk " + (w + 1));

        Map<String, Object> result = new java.util.LinkedHashMap<>();
        result.put("monthName", month.getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH));
        result.put("todayIndex", today.getDayOfWeek().getValue() - 1);
        result.put("currentWeekOfMonth", (today.getDayOfMonth() - 1) / 7);
        String[] types = {TYPE_CALORIES, TYPE_WATER, TYPE_SLEEP};
        double[] targets = {calorieGoal, waterGoalLitres, sleepGoalHours};
        for (int t = 0; t < types.length; t++) {
            List<Double> weekly = new ArrayList<>();
            for (int i = 0; i < 7; i++) weekly.add(valueOf(all.get(monday.plusDays(i).toString()), types[t]));
            List<Double> monthly = new ArrayList<>();
            for (int w = 0; w < weekCount; w++) {
                int first = w * 7 + 1;
                int last = Math.min(first + 6, month.lengthOfMonth());
                monthly.add(average(all, month, first, last, types[t]));
            }
            result.put(types[t], Json.map("target", targets[t],
                    "weekLabels", weekLabels, "weekly", weekly,
                    "monthLabels", monthLabels, "monthly", monthly));
        }
        return result;
    }
}
