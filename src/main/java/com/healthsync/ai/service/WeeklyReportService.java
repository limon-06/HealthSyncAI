package com.healthsync.ai.service;

import com.healthsync.ai.model.LoggedMeal;
import com.healthsync.ai.model.UserProfile;
import com.healthsync.ai.model.WeightLog;
import com.healthsync.ai.model.WeeklySplit;
import com.healthsync.ai.util.Json;

import java.io.IOException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Builds a private, goal-aware Saturday-to-Friday check-in from existing health records. */
public final class WeeklyReportService {
    public static final DayOfWeek WEEK_START = DayOfWeek.SATURDAY;
    private static final double SLEEP_GOAL_HOURS = PersonalizedCalculations.SLEEP_GOAL_HOURS;

    private final WeightLogService weights;
    private final ProfileService profiles;
    private final ProgressService progress;
    private final NutritionService nutrition;
    private final WorkoutService workouts;
    private final RamadanService ramadan;

    public WeeklyReportService(WeightLogService weights, ProfileService profiles, ProgressService progress,
                               NutritionService nutrition, WorkoutService workouts, RamadanService ramadan) {
        this.weights = weights;
        this.profiles = profiles;
        this.progress = progress;
        this.nutrition = nutrition;
        this.workouts = workouts;
        this.ramadan = ramadan;
    }

    public Map<String, Object> report(String username, LocalDate dateInWeek) throws IOException {
        LocalDate today = LocalDate.now(RamadanService.TIME_ZONE);
        if (dateInWeek == null) dateInWeek = today;
        if (dateInWeek.isAfter(today)) throw new IllegalArgumentException("A future week cannot be reported.");

        LocalDate start = dateInWeek.with(TemporalAdjusters.previousOrSame(WEEK_START));
        LocalDate end = start.plusDays(6);
        if (end.isAfter(today)) end = today;
        int daysCounted = Math.toIntExact(ChronoUnit.DAYS.between(start, end) + 1);

        UserProfile profile = profiles.find(username).orElse(null);
        String goal = profile == null ? UserProfile.GOAL_MAINTAIN_WEIGHT : profile.getGoal();
        WeeklySplit split = workouts.getSplit(username);
        int calorieHit = 0, calorieTracked = 0;
        int waterHit = 0, waterTracked = 0;
        int workoutPlanned = 0, workoutDone = 0;
        int sleepTracked = 0;
        double sleepTotal = 0;
        int sleepGoalDays = 0;

        for (LocalDate day = start; !day.isAfter(end); day = day.plusDays(1)) {
            int splitIndex = day.getDayOfWeek().getValue() % 7;
            boolean restDay = split.isRestDay(splitIndex);
            DailyGoals.Goals goals = DailyGoals.forProfile(profile, restDay, ramadan.isActive(username, day));

            List<LoggedMeal> meals = nutrition.mealsFor(username, day.toString());
            if (!meals.isEmpty()) {
                calorieTracked++;
                double calories = meals.stream().mapToDouble(LoggedMeal::getTotalCalories).sum();
                if (calories >= goals.calories * 0.9 && calories <= goals.calories * 1.1) calorieHit++;
            }

            if (nutrition.hasWaterLog(username, day.toString())) {
                waterTracked++;
                if (nutrition.cups(username, day.toString()) >= goals.waterCups) waterHit++;
            }

            Double sleepHours = progress.getValue(username, day, ProgressService.TYPE_SLEEP);
            if (sleepHours != null) {
                sleepTracked++;
                sleepTotal += sleepHours;
                if (sleepHours >= SLEEP_GOAL_HOURS) sleepGoalDays++;
            }

            if (!restDay) {
                workoutPlanned++;
                boolean completed = workouts.itemsFor(username, day.toString()).stream().anyMatch(item -> item.isDone());
                if (completed) workoutDone++;
            }
        }

        double avgSleep = sleepTracked == 0 ? 0 : sleepTotal / sleepTracked;
        String caloriesStatus = ratioStatus(calorieHit, calorieTracked);
        String waterStatus = ratioStatus(waterHit, waterTracked);
        String sleepStatus = sleepTracked == 0 ? "none" : valueStatus(avgSleep / SLEEP_GOAL_HOURS, 1.0, 0.8);
        String workoutStatus = workoutPlanned == 0 ? "none"
                : workoutDone >= Math.max(0, workoutPlanned - 1) ? "good"
                : workoutDone >= Math.ceil(workoutPlanned / 2.0) ? "ok" : "low";

        List<WeightLog> weekWeights = weights.between(username, start, end);
        boolean safeForWeightJudgement = profile != null
                && profile.getAge() >= 18 && !profile.isPregnant() && !profile.isBreastfeeding();
        WeightSummary weight = weightSummary(weekWeights, safeForWeightJudgement, goal, workoutDone, workoutPlanned);

        Map<String, String> statuses = new LinkedHashMap<>();
        statuses.put("weight", weight.status);
        statuses.put("calories", caloriesStatus);
        statuses.put("water", waterStatus);
        statuses.put("sleep", sleepStatus);
        statuses.put("workout", workoutStatus);

        Map<String, Integer> metricWeights = metricWeights(goal);
        int score = score(statuses, metricWeights);
        List<String> insights = insights(goal, weight, calorieHit, calorieTracked, waterHit, waterTracked,
                avgSleep, sleepTracked, workoutDone, workoutPlanned, safeForWeightJudgement);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("weekStart", start.toString());
        out.put("weekEnd", end.toString());
        out.put("daysCounted", daysCounted);
        out.put("goalType", goal);
        out.put("goalScore", score < 0 ? null : score);
        out.put("weight", Json.map(
                "startKg", weight.startKg,
                "endKg", weight.endKg,
                "changeKg", weight.changeKg,
                "hasData", weight.hasData,
                "judged", weight.judged,
                "status", weight.status,
                "logs", weekWeights.size()));
        out.put("calorieDaysHit", calorieHit);
        out.put("calorieDaysLogged", calorieTracked);
        out.put("waterDaysHit", waterHit);
        out.put("waterDaysLogged", waterTracked);
        out.put("avgSleepHours", sleepTracked == 0 ? null : round1(avgSleep));
        out.put("sleepDaysLogged", sleepTracked);
        out.put("sleepGoalHours", SLEEP_GOAL_HOURS);
        out.put("sleepDaysHit", sleepGoalDays);
        out.put("workoutsPlanned", workoutPlanned);
        out.put("workoutsDone", workoutDone);
        out.put("statuses", statuses);
        out.put("insights", insights);
        out.put("missingData", calorieTracked == 0 && waterTracked == 0 && sleepTracked == 0
                && workoutDone == 0 && weekWeights.isEmpty());
        out.put("weightJudgementSkipped", !safeForWeightJudgement);
        out.put("disclaimer", "General wellness tips only, not medical advice.");
        return out;
    }

    private static WeightSummary weightSummary(List<WeightLog> logs, boolean safe, String goal,
                                               int workoutsDone, int workoutsPlanned) {
        if (!safe) return new WeightSummary(null, null, null, "habits", false, false);
        if (logs.size() < 2) return new WeightSummary(
                logs.isEmpty() ? null : logs.get(0).getKg(), logs.isEmpty() ? null : logs.get(0).getKg(),
                null, "none", !logs.isEmpty(), false);

        WeightLog first = logs.get(0);
        WeightLog last = logs.get(logs.size() - 1);
        long daysBetween = ChronoUnit.DAYS.between(first.getDate(), last.getDate());
        if (daysBetween < 3) {
            return new WeightSummary(first.getKg(), last.getKg(), round1(last.getKg() - first.getKg()),
                    "none", true, false);
        }
        double weeklyChange = (last.getKg() - first.getKg()) * 7.0 / daysBetween;
        return new WeightSummary(first.getKg(), last.getKg(), round1(weeklyChange),
                weightStatus(goal, weeklyChange, workoutsDone, workoutsPlanned), true, true);
    }

    private static String weightStatus(String goal, double change, int workoutsDone, int workoutsPlanned) {
        if (UserProfile.GOAL_LOSE_WEIGHT.equals(goal)) {
            if (change >= -1.0 && change <= 0) return "good";
            if ((change > 0 && change <= 0.25) || (change < -1.0 && change >= -1.5)) return "ok";
            return "low";
        }
        if (UserProfile.GOAL_GAIN_MUSCLE.equals(goal)) {
            boolean workoutCondition = workoutsPlanned > 0 && workoutsDone >= workoutsPlanned - 1;
            if (change >= 0 && change <= 0.5) return workoutCondition ? "good" : "ok";
            if ((change >= -0.25 && change < 0) || (change > 0.5 && change <= 1.0)) return "ok";
            return "low";
        }
        return "ok";
    }

    private static String ratioStatus(int hit, int tracked) {
        if (tracked == 0) return "none";
        return valueStatus((double) hit / tracked, 0.75, 0.5);
    }

    private static String valueStatus(double value, double goodAt, double okAt) {
        if (value >= goodAt) return "good";
        return value >= okAt ? "ok" : "low";
    }

    private static Map<String, Integer> metricWeights(String goal) {
        Map<String, Integer> weights = new LinkedHashMap<>();
        weights.put("calories", 25);
        weights.put("water", 15);
        weights.put("sleep", 15);
        weights.put("workout", 25);
        weights.put("weight", 20);
        if (UserProfile.GOAL_IMPROVE_ENDURANCE.equals(goal)) {
            weights.put("workout", 40);
            weights.put("weight", 5);
        } else if (UserProfile.GOAL_MAINTAIN_WEIGHT.equals(goal)
                || UserProfile.GOAL_IMPROVE_OVERALL_HEALTH.equals(goal)) {
            weights.put("weight", 5);
        }
        return weights;
    }

    private static int score(Map<String, String> statuses, Map<String, Integer> weights) {
        int totalWeight = 0;
        double total = 0;
        for (Map.Entry<String, Integer> entry : weights.entrySet()) {
            String status = statuses.get(entry.getKey());
            if ("good".equals(status) || "ok".equals(status) || "low".equals(status)) {
                totalWeight += entry.getValue();
                total += entry.getValue() * ("good".equals(status) ? 100 : "ok".equals(status) ? 50 : 0);
            }
        }
        return totalWeight == 0 ? -1 : (int) Math.round(total / totalWeight);
    }

    private static List<String> insights(String goal, WeightSummary weight, int calorieHit, int calorieTracked,
                                         int waterHit, int waterTracked, double avgSleep, int sleepTracked,
                                         int workoutsDone, int workoutsPlanned, boolean safeForWeight) {
        List<String> lines = new ArrayList<>();
        if (!safeForWeight) {
            lines.add("Focus on steady habits; weight change is not scored for your profile.");
        } else if (UserProfile.GOAL_LOSE_WEIGHT.equals(goal) && weight.changeKg != null && weight.changeKg < -1.0) {
            lines.add("Slow down, fast weight loss is not healthy.");
        } else if (weight.judged && UserProfile.GOAL_LOSE_WEIGHT.equals(goal)
                && weight.changeKg >= -0.75 && weight.changeKg <= -0.25) {
            lines.add("Your weight trend is in the gradual range for your goal.");
        } else if (weight.judged && UserProfile.GOAL_GAIN_MUSCLE.equals(goal)
                && "good".equals(weight.status)) {
            lines.add("Your weight trend and completed workouts are supporting your muscle-gain goal.");
        }

        if (calorieTracked > 0) {
            lines.add(calorieHit + " of " + calorieTracked + " logged food days were within 10% of your calorie target. Keep meals regular and nourishing.");
        } else {
            lines.add("Log meals on a few days to see how your eating habits compare with your goal.");
        }
        if (waterTracked > 0) {
            lines.add("You reached your water goal on " + waterHit + " of " + waterTracked + " logged days.");
        } else {
            lines.add("Log water as you drink it to include hydration in next week's check-in.");
        }
        if (sleepTracked > 0) {
            lines.add("Your average logged sleep was " + round1(avgSleep) + " hours; your suggested goal is "
                    + SLEEP_GOAL_HOURS + " hours.");
        } else {
            lines.add("Add a sleep log to include rest in your weekly check-in.");
        }
        if (workoutsPlanned > 0) {
            lines.add("You completed workouts on " + workoutsDone + " of " + workoutsPlanned + " planned training days.");
        } else {
            lines.add("Set your weekly split and log a workout to track training consistency.");
        }
        if (lines.size() > 4) return new ArrayList<>(lines.subList(0, 4));
        return lines;
    }

    private static double round1(double value) {
        return Math.round(value * 10.0) / 10.0;
    }

    private record WeightSummary(Double startKg, Double endKg, Double changeKg, String status,
                                 boolean hasData, boolean judged) { }
}
