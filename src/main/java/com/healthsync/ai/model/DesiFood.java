package com.healthsync.ai.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** One immutable row from the UTF-8 Bangladeshi food catalog. */
public final class DesiFood {
    private static final int COLUMN_COUNT = 13;

    private final String id;
    private final String name;
    private final String banglaName;
    private final List<String> aliases;
    private final String category;
    private final String servingLabel;
    private final double servingGrams;
    private final double kcal;
    private final double protein;
    private final double carbs;
    private final double fat;
    private final List<String> tags;
    private final String confidence;

    private DesiFood(String id, String name, String banglaName, List<String> aliases, String category,
                     String servingLabel, double servingGrams, double kcal, double protein, double carbs,
                     double fat, List<String> tags, String confidence) {
        this.id = id;
        this.name = name;
        this.banglaName = banglaName;
        this.aliases = List.copyOf(aliases);
        this.category = category;
        this.servingLabel = servingLabel;
        this.servingGrams = servingGrams;
        this.kcal = kcal;
        this.protein = protein;
        this.carbs = carbs;
        this.fat = fat;
        this.tags = List.copyOf(tags);
        this.confidence = confidence;
    }

    public static DesiFood fromLine(String line) {
        if (line == null) throw new IllegalArgumentException("Food row is missing.");
        String[] fields = line.split("\\|", -1);
        if (fields.length != COLUMN_COUNT) {
            throw new IllegalArgumentException("Expected " + COLUMN_COUNT + " columns in a desi food row.");
        }
        return new DesiFood(fields[0].trim(), fields[1].trim(), fields[2].trim(),
                splitList(fields[3]), fields[4].trim(), fields[5].trim(),
                number(fields[6], "serving grams"), number(fields[7], "kcal"),
                number(fields[8], "protein"), number(fields[9], "carbs"),
                number(fields[10], "fat"), splitList(fields[11]), fields[12].trim());
    }

    private static List<String> splitList(String value) {
        List<String> items = new ArrayList<>();
        for (String item : value.split(",")) {
            String trimmed = item.trim();
            if (!trimmed.isEmpty()) items.add(trimmed);
        }
        return items;
    }

    private static double number(String value, String field) {
        try {
            double parsed = Double.parseDouble(value.trim());
            if (!Double.isFinite(parsed) || parsed < 0) throw new NumberFormatException();
            return parsed;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid " + field + " in desi food row.", e);
        }
    }

    public String getId() { return id; }
    public String getName() { return name; }
    public String getBanglaName() { return banglaName; }
    public List<String> getAliases() { return aliases; }
    public String getCategory() { return category; }
    public String getServingLabel() { return servingLabel; }
    public double getServingGrams() { return servingGrams; }
    public double getKcal() { return kcal; }
    public double getProtein() { return protein; }
    public double getCarbs() { return carbs; }
    public double getFat() { return fat; }
    public List<String> getTags() { return tags; }
    public String getConfidence() { return confidence; }

    public boolean hasTag(String tag) {
        if (tag == null || tag.isBlank()) return false;
        return tags.stream().anyMatch(value -> value.toLowerCase(Locale.ROOT).equals(tag.trim().toLowerCase(Locale.ROOT)));
    }

    public FoodItem toFoodItem() {
        return new FoodItem(id, name, "", "", servingLabel, kcal, carbs, protein, fat, "desi", banglaName);
    }
}
