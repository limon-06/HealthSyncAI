package com.healthsync.ai.model;

import com.healthsync.ai.storage.Storable;

import java.util.UUID;

/** One food entry the user logged. Nutrition values are per serving; totals are calculated. */
public class LoggedMeal implements Storable {
    private final String id;
    private final String username;
    private final String date;        // yyyy-MM-dd
    private final String mealType;    // breakfast/lunch/dinner/snack or Ramadan sehri/iftar/snack
    private final String foodName;
    private final double servings;
    private final double caloriesPerServing, proteinPerServing, carbsPerServing, fatPerServing;
    private final String servingLabel;   // e.g. "30 g" or "1 bowl"
    private final String imageUrl;       // photo from Open Food Facts (may be empty)

    /** Constructor 1: a new meal (random id). */
    public LoggedMeal(String username, String date, String mealType, String foodName, double servings,
                      double calories, double protein, double carbs, double fat) {
        this(UUID.randomUUID().toString().substring(0, 8), username, date, mealType, foodName,
                servings, calories, protein, carbs, fat);
    }

    /** Constructor 2 (overloading): a meal with an existing id. */
    public LoggedMeal(String id, String username, String date, String mealType, String foodName, double servings,
                      double calories, double protein, double carbs, double fat) {
        this(id, username, date, mealType, foodName, servings, calories, protein, carbs, fat, "1 serving", "");
    }

    /** Constructor 3 (overloading): the full meal, with serving label and photo. */
    public LoggedMeal(String id, String username, String date, String mealType, String foodName, double servings,
                      double calories, double protein, double carbs, double fat, String servingLabel, String imageUrl) {
        if (servings <= 0 || servings > 1000) throw new IllegalArgumentException("Servings must be between 0 and 1000.");
        if (foodName == null || foodName.isBlank()) throw new IllegalArgumentException("Food name is required.");
        if (calories < 0 || protein < 0 || carbs < 0 || fat < 0) throw new IllegalArgumentException("Nutrition values cannot be negative.");
        this.servingLabel = servingLabel == null || servingLabel.isBlank() ? "1 serving" : servingLabel;
        this.imageUrl = imageUrl == null ? "" : imageUrl;
        this.id = id;
        this.username = username;
        this.date = date;
        this.mealType = mealType;
        this.foodName = foodName;
        this.servings = servings;
        this.caloriesPerServing = calories;
        this.proteinPerServing = protein;
        this.carbsPerServing = carbs;
        this.fatPerServing = fat;
    }

    public static LoggedMeal fromFields(String[] f) {
        return new LoggedMeal(f[0], f[1], f[2], f[3], f[4], Double.parseDouble(f[5]),
                Double.parseDouble(f[6]), Double.parseDouble(f[7]), Double.parseDouble(f[8]), Double.parseDouble(f[9]),
                f.length > 10 ? f[10] : "1 serving", f.length > 11 ? f[11] : "");
    }

    /** Returns a changed copy with a new number of servings (the meal itself never changes). */
    public LoggedMeal withServings(double newServings) {
        return new LoggedMeal(id, username, date, mealType, foodName, newServings,
                caloriesPerServing, proteinPerServing, carbsPerServing, fatPerServing, servingLabel, imageUrl);
    }

    public String getId() { return id; }
    public String getUsername() { return username; }
    public String getDate() { return date; }
    public String getMealType() { return mealType; }
    public String getFoodName() { return foodName; }
    public double getServings() { return servings; }
    public String getServingLabel() { return servingLabel; }
    public String getImageUrl() { return imageUrl; }
    public double getCaloriesPerServing() { return caloriesPerServing; }
    public double getProteinPerServing() { return proteinPerServing; }
    public double getCarbsPerServing() { return carbsPerServing; }
    public double getFatPerServing() { return fatPerServing; }

    public double getTotalCalories() { return caloriesPerServing * servings; }
    public double getTotalProtein() { return proteinPerServing * servings; }
    public double getTotalCarbs() { return carbsPerServing * servings; }
    public double getTotalFat() { return fatPerServing * servings; }

    @Override public String getKey() { return id; }

    @Override
    public String[] toFields() {
        return new String[]{id, username, date, mealType, foodName, String.valueOf(servings),
                String.valueOf(caloriesPerServing), String.valueOf(proteinPerServing),
                String.valueOf(carbsPerServing), String.valueOf(fatPerServing), servingLabel, imageUrl};
    }
}
