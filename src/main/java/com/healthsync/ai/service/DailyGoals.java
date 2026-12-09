package com.healthsync.ai.service;

import com.healthsync.ai.model.UserProfile;

/** Turns a UserProfile into today's calorie and water goals. */
public final class DailyGoals {
    private DailyGoals() {}

    /** Used until the user has saved a profile. */
    public static final int DEFAULT_CALORIES = 2000;
    public static final double DEFAULT_WATER_CUPS = 10.0;

    public static class Goals {
        public final int calories;
        public final double waterCups;
        public final double waterLitres;

        Goals(int calories, double waterCups) {
            this.calories = calories >= 0 && calories <= 100000 ? calories : 0;
            this.waterCups = waterCups >= 0 && waterCups <= 10000 ? waterCups : 0;
            this.waterLitres = this.waterCups / 4.0;
        }
    }

    /** profile may be null (not filled in yet). isRestDay only matters for the "Improve Endurance" goal. */
    public static Goals forProfile(UserProfile profile, boolean isRestDay) {
        return forProfile(profile, isRestDay, false);
    }

    /** During Ramadan, pauses weight-loss deficits and avoids reducing high-risk users' existing calorie goal. */
    public static Goals forProfile(UserProfile profile, boolean isRestDay, boolean ramadanActive) {
        if (profile == null) return new Goals(DEFAULT_CALORIES, DEFAULT_WATER_CUPS);

        int calories = PersonalizedCalculations.calculateDailyCalories(
                profile.getGender(), profile.getWeightKg(), profile.getHeightCm(), profile.getAge(),
                profile.getActivityLevel(), profile.getGoal(), isRestDay);
        if (ramadanActive) {
            int maintenance = PersonalizedCalculations.calculateDailyCalories(
                    profile.getGender(), profile.getWeightKg(), profile.getHeightCm(), profile.getAge(),
                    profile.getActivityLevel(), UserProfile.GOAL_MAINTAIN_WEIGHT, isRestDay);
            if (profile.isPregnant() || profile.isBreastfeeding()) {
                calories = Math.max(calories, maintenance);
            } else if (UserProfile.GOAL_LOSE_WEIGHT.equals(profile.getGoal())) {
                calories = maintenance;
            }
        }
        double litres = PersonalizedCalculations.calculateDailyWaterLitres(
                profile.getGender(), profile.getWeightKg(), profile.getActivityLevel(), profile.getGoal(),
                profile.isPregnant(), profile.isBreastfeeding());
        double cups = PersonalizedCalculations.litresToCups(litres);
        if (ramadanActive) cups = Math.max(1, Math.round(cups));

        // Guard against nonsense input producing a zero/negative goal
        return new Goals(Math.max(calories, 1), Math.max(cups, 1.0));
    }
}
