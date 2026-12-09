package com.healthsync.ai.service;

import com.healthsync.ai.model.UserProfile;
import com.healthsync.ai.model.WeeklySplit;
import com.healthsync.ai.model.WorkoutItem;
import com.healthsync.ai.util.Json;

import java.io.IOException;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/** Builds gentle recovery notes from the user's saved weekly activity. */
public final class OverworkService {
    private static final double LOW_CALORIE_RATIO = 0.70;
    private static final double HIGH_CALORIE_RATIO = 1.15;

    private final ProfileService profiles;
    private final ProgressService progress;
    private final WorkoutService workouts;

    public OverworkService(ProfileService profiles, ProgressService progress, WorkoutService workouts) {
        this.profiles = profiles;
        this.progress = progress;
        this.workouts = workouts;
    }

    /** Returns recovery warnings for the current Saturday-start week. */
    public List<Map<String, Object>> currentWeekWarnings(String username) throws IOException {
        LocalDate today = LocalDate.now(RamadanService.TIME_ZONE);
        LocalDate start = today.with(TemporalAdjusters.previousOrSame(WeeklyReportService.WEEK_START));
        UserProfile profile = profiles.find(username).orElse(null);
        WeeklySplit split = workouts.getSplit(username);

        int workoutsPlanned = 0;
        int highCalorieDays = 0;
        int lowCalorieDays = 0;
        int shortSleepDays = 0;
        int completedWorkoutDays = 0;
        Set<LocalDate> workoutDays = new TreeSet<>();
        Map<LocalDate, Set<String>> muscleGroupsByDay = new TreeMap<>();

        for (LocalDate day = start; !day.isAfter(today); day = day.plusDays(1)) {
            int splitIndex = day.getDayOfWeek().getValue() % 7;
            boolean restDay = split.isRestDay(splitIndex);
            if (!restDay) workoutsPlanned++;

            Set<String> groups = new LinkedHashSet<>();
            boolean completedWorkout = false;
            for (WorkoutItem item : workouts.itemsFor(username, day.toString())) {
                if (!item.isDone()) continue;
                completedWorkout = true;
                String group = item.getGroup().trim().toLowerCase(Locale.ROOT);
                if (!group.isEmpty()) groups.add(group);
            }
            if (completedWorkout) {
                workoutDays.add(day);
                muscleGroupsByDay.put(day, groups);
                completedWorkoutDays++;
            }

            Double calories = progress.getValue(username, day, ProgressService.TYPE_CALORIES);
            if (calories != null) {
                int calorieGoal = DailyGoals.forProfile(profile, restDay).calories;
                if (calories > calorieGoal * HIGH_CALORIE_RATIO) highCalorieDays++;
                if (calories < calorieGoal * LOW_CALORIE_RATIO) lowCalorieDays++;
            }

            Double sleepHours = progress.getValue(username, day, ProgressService.TYPE_SLEEP);
            if (sleepHours != null && sleepHours < 6.0) shortSleepDays++;
        }

        List<Map<String, Object>> warnings = new ArrayList<>();
        if (completedWorkoutDays >= workoutsPlanned + 2
                || hasSixDayStreak(start, today, workoutDays)
                || hasRepeatedMuscleGroupWithin48Hours(muscleGroupsByDay)) {
            warnings.add(warning("REST", "Take a rest day. A light walk or stretching is enough tomorrow."));
        }
        if (highCalorieDays >= 3) {
            warnings.add(warning("OVEREATING",
                    "Your logged calories were above goal on several days. Keep meals regular and nourishing; no extreme changes are needed."));
        }
        if (shortSleepDays >= 3 && completedWorkoutDays >= 3) {
            warnings.add(warning("SLEEP", "Prioritize sleep and recovery."));
        }
        if (lowCalorieDays >= 3) {
            warnings.add(warning("UNDEREATING",
                    "Eating too little can hurt recovery and energy. Do not cut more."));
        }
        return warnings;
    }

    private static boolean hasSixDayStreak(LocalDate start, LocalDate today, Set<LocalDate> workoutDays) {
        int streak = 0;
        for (LocalDate day = start; !day.isAfter(today); day = day.plusDays(1)) {
            streak = workoutDays.contains(day) ? streak + 1 : 0;
            if (streak >= 6) return true;
        }
        return false;
    }

    private static boolean hasRepeatedMuscleGroupWithin48Hours(Map<LocalDate, Set<String>> groupsByDay) {
        List<Map.Entry<LocalDate, Set<String>>> days = new ArrayList<>(groupsByDay.entrySet());
        for (int i = 0; i < days.size(); i++) {
            for (int j = i + 1; j < days.size(); j++) {
                long gap = ChronoUnit.DAYS.between(days.get(i).getKey(), days.get(j).getKey());
                if (gap > 2) break;
                if (gap == 0) continue;
                Set<String> repeated = new HashSet<>(days.get(i).getValue());
                repeated.retainAll(days.get(j).getValue());
                if (!repeated.isEmpty()) return true;
            }
        }
        return false;
    }

    private static Map<String, Object> warning(String type, String message) {
        return Json.map("type", type, "message", message);
    }
}
