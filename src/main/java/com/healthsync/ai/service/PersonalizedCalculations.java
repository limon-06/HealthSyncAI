package com.healthsync.ai.service;

import com.healthsync.ai.model.UserProfile;

/**
 * Calculates the daily calorie goal, water goal and sleep suggestion from a user's profile.
 * (Ported from the HealthSync Android app; the website stores height in cm and weight in kg,
 * so the main methods take metric values and the imperial versions just convert first.)
 */
public final class PersonalizedCalculations {
    private PersonalizedCalculations() {}

    /** Sleep goal used on the Sleep page (hours). */
    public static final double SLEEP_GOAL_HOURS = 8.0;

    // ---------------------------------------------------------
    // CALORIES (Mifflin-St Jeor BMR x activity + goal adjustment)
    // ---------------------------------------------------------
    public static int calculateDailyCalories(String gender, double weightKg, double heightCm, int age,
                                             String activityLevel, String goal, boolean isRestDay) {
        double bmr;
        if ("Male".equalsIgnoreCase(gender)) {
            bmr = (10 * weightKg) + (6.25 * heightCm) - (5 * age) + 5;
        } else {
            bmr = (10 * weightKg) + (6.25 * heightCm) - (5 * age) - 161;
        }
        double tdee = bmr * getActivityMultiplier(activityLevel);
        return (int) Math.round(tdee + getCalorieGoalAdjustment(goal, isRestDay));
    }

    /** Method overloading: the same calculation with pounds, feet and inches. */
    public static int calculateDailyCalories(String gender, int weightLbs, int heightFt, int heightIn, int age,
                                             String activityLevel, String goal, boolean isRestDay) {
        return calculateDailyCalories(gender, lbsToKg(weightLbs), feetInchesToCm(heightFt, heightIn),
                age, activityLevel, goal, isRestDay);
    }

    private static double getActivityMultiplier(String activityLevel) {
        if (activityLevel == null) return 1.2;
        return switch (activityLevel) {
            case UserProfile.ACTIVITY_LIGHTLY_ACTIVE -> 1.375;
            case UserProfile.ACTIVITY_MODERATELY_ACTIVE -> 1.55;
            case UserProfile.ACTIVITY_VERY_ACTIVE -> 1.725;
            case UserProfile.ACTIVITY_EXTRA_ACTIVE -> 1.9;
            default -> 1.2;   // sedentary
        };
    }

    /** Improve Endurance: +300 kcal on active days, +200 on rest days. */
    private static double getCalorieGoalAdjustment(String goal, boolean isRestDay) {
        if (goal == null) return 0;
        return switch (goal) {
            case UserProfile.GOAL_LOSE_WEIGHT -> -400;
            case UserProfile.GOAL_GAIN_MUSCLE -> 250;
            case UserProfile.GOAL_IMPROVE_ENDURANCE -> isRestDay ? 200 : 300;
            default -> 0;
        };
    }

    // ---------------------------------------------------------
    // WATER (litres per day)
    // ---------------------------------------------------------
    public static double calculateDailyWaterLitres(String gender, double weightKg, String activityLevel,
                                                   String goal, boolean isPregnant, boolean isBreastfeeding) {
        double base = weightKg * 0.033;
        boolean female = "Female".equalsIgnoreCase(gender);
        if (female) base -= 0.3;
        base += getWaterActivityAdjustment(activityLevel);
        base += getWaterGoalAdjustment(goal);
        if (female) {
            if (isPregnant) base += 0.4;
            if (isBreastfeeding) base += 0.8;
        }
        return Math.round(base * 100.0) / 100.0;
    }

    /** Method overloading: the same calculation with pounds. */
    public static double calculateDailyWaterLitres(String gender, int weightLbs, String activityLevel,
                                                   String goal, boolean isPregnant, boolean isBreastfeeding) {
        return calculateDailyWaterLitres(gender, lbsToKg(weightLbs), activityLevel, goal, isPregnant, isBreastfeeding);
    }

    /** 1 cup = 250 ml, so 1 L = 4 cups. */
    public static double litresToCups(double litres) {
        return Math.round(litres * 4.0 * 10.0) / 10.0;
    }

    private static double getWaterActivityAdjustment(String activityLevel) {
        if (activityLevel == null) return 0;
        return switch (activityLevel) {
            case UserProfile.ACTIVITY_LIGHTLY_ACTIVE, UserProfile.ACTIVITY_MODERATELY_ACTIVE -> 0.35;
            case UserProfile.ACTIVITY_VERY_ACTIVE -> 0.6;
            case UserProfile.ACTIVITY_EXTRA_ACTIVE -> 1.0;
            default -> 0.0;
        };
    }

    private static double getWaterGoalAdjustment(String goal) {
        if (goal == null) return 0;
        return switch (goal) {
            case UserProfile.GOAL_LOSE_WEIGHT, UserProfile.GOAL_GAIN_MUSCLE, UserProfile.GOAL_IMPROVE_ENDURANCE -> 0.3;
            default -> 0.0;
        };
    }

    // ---------------------------------------------------------
    // SLEEP SUGGESTION (a suggestion only, not medical advice)
    // ---------------------------------------------------------
    public static String getSleepSuggestion(int age) {
        if (age < 14) return "9 to 11 hours";
        if (age <= 17) return "8 to 10 hours";
        if (age <= 64) return "7 to 9 hours";
        return "7 to 8 hours";
    }

    // ---------------------------------------------------------
    // UNIT CONVERSION HELPERS
    // ---------------------------------------------------------
    public static double lbsToKg(int lbs) { return lbs / 2.2046; }

    public static double feetInchesToCm(int feet, int inches) { return (feet * 30.48) + (inches * 2.54); }
}
