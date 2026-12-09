package com.healthsync.ai.service;

import com.healthsync.ai.model.CatchUp;
import com.healthsync.ai.model.UserProfile;
import com.healthsync.ai.model.WeeklySplit;
import com.healthsync.ai.model.WorkoutItem;
import com.healthsync.ai.storage.TextFileStore;
import com.healthsync.ai.util.Json;

import java.io.IOException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Creates and tracks missed-workout catch-up tasks within the current week. */
public final class CatchUpService {
    public static final DayOfWeek WEEK_START = DayOfWeek.SATURDAY;
    private static final String FILE = "catchups.txt";
    private static final String OPTIONAL_SUGGESTION =
            "Catch-up workouts are optional. Follow a comfortable routine and rest when needed.";

    private final TextFileStore store;
    private final ProfileService profiles;
    private final WorkoutService workouts;
    private final NutritionService nutrition;
    private final OverworkService overwork;

    public CatchUpService(TextFileStore store, ProfileService profiles, WorkoutService workouts,
                          NutritionService nutrition, OverworkService overwork) {
        this.store = store;
        this.profiles = profiles;
        this.workouts = workouts;
        this.nutrition = nutrition;
        this.overwork = overwork;
    }

    /** Creates missing tasks on demand, then returns the current week's tasks and water suggestion. */
    public synchronized Map<String, Object> get(String username, double waterGoalCups) throws IOException {
        LocalDate today = LocalDate.now(RamadanService.TIME_ZONE);
        LocalDate weekStart = today.with(TemporalAdjusters.previousOrSame(WEEK_START));
        expirePreviousWeeks(username, weekStart);

        UserProfile profile = profiles.find(username).orElse(null);
        boolean eligible = isEligible(profile);
        List<MissedWorkout> missed = missedWorkouts(username, weekStart, today);
        List<CatchUp> current = recordsForWeek(username, weekStart);

        if (eligible && !hasRestWarning(username)) {
            createTasks(username, weekStart, today, missed, current);
            current = recordsForWeek(username, weekStart);
        }

        Map<String, LocalDate> dueDates = dueDatesFor(username, weekStart, current);
        List<Map<String, Object>> items = new ArrayList<>();
        int madeUpCount = 0;
        for (CatchUp task : current) {
            if (CatchUp.DONE.equals(task.getStatus())) madeUpCount++;
            if (eligible && !CatchUp.EXPIRED.equals(task.getStatus())) {
                items.add(Json.map("id", task.getId(), "weekStart", task.getWeekStart().toString(),
                        "originalDate", task.getOriginalDate().toString(), "exercise", task.getExercise(),
                        "status", task.getStatus(),
                        "dueDate", dueDates.containsKey(task.getId()) ? dueDates.get(task.getId()).toString() : null));
            }
        }

        int waterBonus = waterBonusCups(username, today, waterGoalCups);
        return Json.map("items", items, "missedCount", eligible ? missed.size() : 0,
                "madeUpCount", eligible ? madeUpCount : 0, "waterBonusCups", waterBonus,
                "eligible", eligible, "suggestion", eligible ? "" : OPTIONAL_SUGGESTION);
    }

    /** Counts for the weekly check-in without creating any catch-up records. */
    public synchronized Map<String, Object> currentWeekSummary(String username) throws IOException {
        LocalDate today = LocalDate.now(RamadanService.TIME_ZONE);
        LocalDate weekStart = today.with(TemporalAdjusters.previousOrSame(WEEK_START));
        UserProfile profile = profiles.find(username).orElse(null);
        boolean eligible = isEligible(profile);
        if (!eligible) return Json.map("missedCount", 0, "madeUpCount", 0, "catchupsEligible", false);

        int missedCount = missedWorkouts(username, weekStart, today).size();
        int madeUpCount = 0;
        for (CatchUp task : recordsForWeek(username, weekStart)) {
            if (CatchUp.DONE.equals(task.getStatus())) madeUpCount++;
        }
        return Json.map("missedCount", missedCount, "madeUpCount", madeUpCount, "catchupsEligible", true);
    }

    /** Lets the existing workout checkbox update both its workout row and catch-up status. */
    public synchronized boolean setWorkoutDone(String username, String id, boolean done) throws IOException {
        Optional<String[]> row = store.findByKey(FILE, id);
        if (row.isEmpty()) return false;
        CatchUp task = CatchUp.fromFields(row.get());
        if (!task.getUsername().equals(username) || CatchUp.EXPIRED.equals(task.getStatus())) return false;

        workouts.setDone(username, id, done);
        task.setStatus(done ? CatchUp.DONE : CatchUp.PENDING);
        store.update(FILE, task);
        return true;
    }

    private void expirePreviousWeeks(String username, LocalDate currentWeekStart) throws IOException {
        for (CatchUp task : allForUser(username)) {
            if (task.getWeekStart().isBefore(currentWeekStart) && CatchUp.PENDING.equals(task.getStatus())) {
                task.setStatus(CatchUp.EXPIRED);
                store.update(FILE, task);
            }
        }
    }

    private void createTasks(String username, LocalDate weekStart, LocalDate today,
                             List<MissedWorkout> missed, List<CatchUp> existing) throws IOException {
        if (existing.size() >= 2) return;
        WeeklySplit split = workouts.getSplit(username);
        Map<String, LocalDate> dueDates = dueDatesFor(username, weekStart, existing);
        Set<LocalDate> reservedDays = new HashSet<>(dueDates.values());
        Set<LocalDate> existingMisses = new LinkedHashSet<>();
        for (CatchUp task : existing) existingMisses.add(task.getOriginalDate());

        int taskCount = existing.size();
        for (MissedWorkout missedWorkout : missed) {
            if (taskCount >= 2) break;
            if (existingMisses.contains(missedWorkout.date())) continue;

            LocalDate dueDate = nextAvailableWorkoutDay(username, split, today, weekStart.plusDays(6),
                    missedWorkout.exercise(), reservedDays);
            if (dueDate == null) break;

            CatchUp task = new CatchUp(username, weekStart, missedWorkout.date(), missedWorkout.exercise());
            WorkoutItem workout = new WorkoutItem(task.getId(), username, dueDate.toString(),
                    "Catch-up: " + missedWorkout.exercise(), missedWorkout.exercise(), "As planned", "", false);
            store.append(FILE, task);
            try {
                workouts.add(workout);
            } catch (IOException | IllegalArgumentException error) {
                try {
                    store.delete(FILE, task.getId());
                } catch (IOException cleanupError) {
                    error.addSuppressed(cleanupError);
                }
                throw error;
            }
            dueDates.put(task.getId(), dueDate);
            reservedDays.add(dueDate);
            existingMisses.add(missedWorkout.date());
            taskCount++;
        }
    }

    private LocalDate nextAvailableWorkoutDay(String username, WeeklySplit split, LocalDate today,
                                             LocalDate weekEnd, String exercise,
                                             Set<LocalDate> reservedDays) throws IOException {
        String taskName = "Catch-up: " + exercise;
        for (LocalDate day = today.plusDays(1); !day.isAfter(weekEnd); day = day.plusDays(1)) {
            int splitIndex = day.getDayOfWeek().getValue() % 7;
            if (split.isRestDay(splitIndex) || reservedDays.contains(day)) continue;
            boolean nameUsed = workouts.itemsFor(username, day.toString()).stream()
                    .anyMatch(item -> item.getName().equalsIgnoreCase(taskName));
            if (!nameUsed) return day;
        }
        return null;
    }

    private List<MissedWorkout> missedWorkouts(String username, LocalDate weekStart, LocalDate today)
            throws IOException {
        WeeklySplit split = workouts.getSplit(username);
        List<MissedWorkout> missed = new ArrayList<>();
        for (LocalDate day = weekStart; day.isBefore(today); day = day.plusDays(1)) {
            int splitIndex = day.getDayOfWeek().getValue() % 7;
            if (split.isRestDay(splitIndex)) continue;
            boolean completed = workouts.itemsFor(username, day.toString()).stream().anyMatch(WorkoutItem::isDone);
            if (!completed) missed.add(new MissedWorkout(day, split.get(splitIndex)));
        }
        return missed;
    }

    private List<CatchUp> recordsForWeek(String username, LocalDate weekStart) throws IOException {
        List<CatchUp> records = new ArrayList<>();
        for (CatchUp task : allForUser(username)) {
            if (task.getWeekStart().equals(weekStart)) records.add(task);
        }
        return records;
    }

    private List<CatchUp> allForUser(String username) throws IOException {
        List<CatchUp> records = new ArrayList<>();
        for (String[] row : store.readAll(FILE)) {
            if (row.length >= 6 && row[1].equals(username)) records.add(CatchUp.fromFields(row));
        }
        return records;
    }

    private Map<String, LocalDate> dueDatesFor(String username, LocalDate weekStart, List<CatchUp> tasks)
            throws IOException {
        Set<String> ids = new HashSet<>();
        for (CatchUp task : tasks) ids.add(task.getId());
        Map<String, LocalDate> dueDates = new HashMap<>();
        for (LocalDate day = weekStart; !day.isAfter(weekStart.plusDays(6)); day = day.plusDays(1)) {
            for (WorkoutItem item : workouts.itemsFor(username, day.toString())) {
                if (ids.contains(item.getId())) dueDates.put(item.getId(), day);
            }
        }
        return dueDates;
    }

    private int waterBonusCups(String username, LocalDate today, double waterGoalCups) throws IOException {
        LocalDate yesterday = today.minusDays(1);
        if (!nutrition.hasWaterLog(username, yesterday.toString())) return 0;
        double deficit = waterGoalCups - nutrition.cups(username, yesterday.toString());
        if (deficit <= 0) return 0;
        return Math.min(2, Math.max(1, (int) Math.ceil(deficit)));
    }

    private boolean hasRestWarning(String username) throws IOException {
        return overwork.currentWeekWarnings(username).stream()
                .anyMatch(warning -> "REST".equals(warning.get("type")));
    }

    private static boolean isEligible(UserProfile profile) {
        return profile == null || (profile.getAge() >= 18 && !profile.isPregnant() && !profile.isBreastfeeding());
    }

    private record MissedWorkout(LocalDate date, String exercise) { }
}
