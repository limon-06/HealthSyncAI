package com.healthsync.ai.service;

import com.healthsync.ai.model.FoodItem;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Built-in list of common foods (per serving). Used for suggestions and as an offline fallback for food search. */
public final class FoodCatalog {
    private FoodCatalog() {}

    // name, serving, kcal, protein g, carbs g, fat g
    private static final Object[][] ROWS = {
            {"Peanut Butter Toast", "2 slices", 390, 14, 36, 22},
            {"Trail Mix", "1/2 cup", 350, 10, 33, 22},
            {"Protein Shake with Milk", "1 shake", 300, 35, 20, 8},
            {"Salmon with Rice", "1 plate", 620, 40, 55, 24},
            {"Chicken Burrito Bowl", "1 bowl", 650, 42, 70, 20},
            {"Whole Milk", "1 cup", 150, 8, 12, 8},
            {"Avocado Toast with Egg", "1 slice", 330, 13, 28, 19},
            {"Beef and Pasta", "1 plate", 700, 38, 75, 24},
            {"Bagel with Cream Cheese", "1 bagel", 380, 12, 58, 11},
            {"Granola with Yogurt", "1 bowl", 420, 16, 60, 13},
            {"Grilled Chicken Breast", "4 oz", 185, 35, 0, 4},
            {"Greek Yogurt (plain, nonfat)", "1 cup", 130, 23, 9, 0},
            {"Hard-Boiled Eggs", "2 eggs", 155, 13, 1, 11},
            {"Garden Salad with Tuna", "1 bowl", 250, 28, 10, 10},
            {"Vegetable Stir-Fry with Tofu", "1 plate", 300, 18, 25, 14},
            {"Cottage Cheese with Berries", "1 cup", 200, 25, 18, 3},
            {"Turkey Lettuce Wraps", "3 wraps", 220, 26, 8, 9},
            {"Apple with Almonds", "1 apple + 10 almonds", 165, 3, 27, 7},
            {"Oatmeal with Banana", "1 bowl", 310, 9, 58, 5},
            {"Banana", "1 large", 120, 1, 31, 0},
            {"Whole Wheat Pasta", "1.5 cups", 300, 12, 60, 2},
            {"Sweet Potato", "1 medium", 115, 2, 27, 0},
            {"Brown Rice and Beans", "1 bowl", 350, 13, 68, 3},
            {"Whole Wheat Bagel with Honey", "1 bagel", 330, 11, 70, 2},
            {"Fruit Smoothie", "16 oz", 250, 6, 55, 2},
            {"Turkey Sandwich", "1 sandwich", 350, 25, 38, 10},
            {"Lentil Soup", "1.5 cups", 270, 18, 45, 2},
            {"Hummus with Veggies", "1/4 cup + veggies", 180, 6, 20, 9},
            {"Grilled Fish Tacos", "2 tacos", 400, 28, 40, 14},
            {"Quinoa Salad", "1 bowl", 330, 12, 45, 12},
    };

    private static final List<FoodItem> FOODS = new ArrayList<>();

    static {
        for (Object[] r : ROWS) {
            String name = (String) r[0];
            FOODS.add(new FoodItem("suggest_" + name.toLowerCase(Locale.US).replaceAll("[^a-z0-9]+", "_"),
                    name, "HealthSync suggestion", "", (String) r[1],
                    (Integer) r[2], (Integer) r[4], (Integer) r[3], (Integer) r[5]));
        }
    }

    /** A copy of the whole built-in list. */
    public static List<FoodItem> all() {
        return new ArrayList<>(FOODS);
    }

    /** Foods whose name contains the text (case-insensitive). */
    public static List<FoodItem> search(String query) {
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        List<FoodItem> out = new ArrayList<>();
        for (FoodItem f : FOODS) if (q.isEmpty() || f.getName().toLowerCase(Locale.ROOT).contains(q)) out.add(f);
        return out;
    }
}
