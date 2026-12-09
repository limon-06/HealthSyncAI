package com.healthsync.ai.model;

import java.util.Locale;

/**
 * A food from a local catalog or Open Food Facts.
 * All nutrition values are PER SERVING. It is only a search result; it is not saved until it becomes a LoggedMeal.
 */
public class FoodItem {
    private final String code;          // barcode or built-in id
    private final String name;
    private final String brand;
    private final String imageUrl;      // may be empty
    private final String servingLabel;  // e.g. "30 g"
    private final String source;
    private final String banglaName;
    private final double kcal, carbsG, proteinG, fatG;

    public FoodItem(String code, String name, String brand, String imageUrl, String servingLabel,
                    double kcal, double carbsG, double proteinG, double fatG) {
        this(code, name, brand, imageUrl, servingLabel, kcal, carbsG, proteinG, fatG, "builtin", "");
    }

    public FoodItem(String code, String name, String brand, String imageUrl, String servingLabel,
                    double kcal, double carbsG, double proteinG, double fatG, String source, String banglaName) {
        this.code = code == null ? "" : code;
        this.name = name == null ? "" : name;
        this.brand = brand == null ? "" : brand;
        this.imageUrl = imageUrl == null ? "" : imageUrl;
        this.servingLabel = servingLabel == null ? "" : servingLabel;
        this.source = source == null ? "builtin" : source;
        this.banglaName = banglaName == null ? "" : banglaName;
        this.kcal = valid(kcal);
        this.carbsG = valid(carbsG);
        this.proteinG = valid(proteinG);
        this.fatG = valid(fatG);
    }

    /** Only accept 0 to 100000 per serving, otherwise use 0. */
    private static double valid(double v) {
        return v >= 0 && v <= 100000 ? v : 0;
    }

    public String getCode() { return code; }
    public String getName() { return name; }
    public String getBrand() { return brand; }
    public String getImageUrl() { return imageUrl; }
    public String getServingLabel() { return servingLabel; }
    public String getSource() { return source; }
    public String getBanglaName() { return banglaName; }
    public double getKcal() { return kcal; }
    public double getCarbsG() { return carbsG; }
    public double getProteinG() { return proteinG; }
    public double getFatG() { return fatG; }

    /** Turns this food into a meal entry (1 serving) for the given user, day and meal type. */
    public LoggedMeal toMeal(String username, String date, String mealType) {
        return new LoggedMeal(java.util.UUID.randomUUID().toString().substring(0, 8), username, date, mealType,
                name, 1.0, kcal, proteinG, carbsG, fatG, servingLabel, imageUrl);
    }

    @Override
    public String toString() {
        return String.format(Locale.US, "%s (%s, %.0f kcal)", name, servingLabel, kcal);
    }
}
