package com.healthsync.ai.model;

import com.healthsync.ai.storage.Storable;

/** One record per user per day: calories eaten, litres of water and hours slept (null = nothing logged). */
public class DailyProgress implements Storable {
    private final String username;
    private final String date;     // yyyy-MM-dd
    private Double calories;
    private Double waterLitres;
    private Double sleepHours;

    public DailyProgress(String username, String date) {
        this(username, date, null, null, null);
    }

    public DailyProgress(String username, String date, Double calories, Double waterLitres, Double sleepHours) {
        this.username = username;
        this.date = date;
        this.calories = calories;
        this.waterLitres = waterLitres;
        this.sleepHours = sleepHours;
    }

    public static String keyFor(String username, String date) { return username + "_" + date; }

    public static DailyProgress fromFields(String[] f) {
        return new DailyProgress(f[1], f[2], parse(f[3]), parse(f[4]), parse(f[5]));
    }

    private static Double parse(String s) { return s == null || s.isBlank() ? null : Double.valueOf(s); }
    private static String text(Double d) { return d == null ? "" : String.valueOf(d); }

    public String getUsername() { return username; }
    public String getDate() { return date; }
    public Double getCalories() { return calories; }
    public Double getWaterLitres() { return waterLitres; }
    public Double getSleepHours() { return sleepHours; }
    public void setCalories(Double calories) { this.calories = calories; }
    public void setWaterLitres(Double waterLitres) { this.waterLitres = waterLitres; }
    public void setSleepHours(Double sleepHours) { this.sleepHours = sleepHours; }

    @Override public String getKey() { return keyFor(username, date); }

    @Override
    public String[] toFields() {
        return new String[]{getKey(), username, date, text(calories), text(waterLitres), text(sleepHours)};
    }
}
