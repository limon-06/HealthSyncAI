package com.healthsync.ai.service;

import com.healthsync.ai.model.FoodItem;
import com.healthsync.ai.model.HydrationLog;
import com.healthsync.ai.model.LoggedMeal;
import com.healthsync.ai.storage.TextFileStore;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Meals (meals.txt) and water (hydration.txt). Every change also updates the Progress history. */
public class NutritionService {
    public static final List<String> MEAL_TYPES = List.of("breakfast", "lunch", "dinner", "snack");
    public static final List<String> RAMADAN_MEAL_TYPES = List.of("sehri", "iftar", "snack");
    private static final String MEALS = "meals.txt";
    private static final String HYDRATION = "hydration.txt";

    /** Calories and macros of a day, summed from meals x servings. */
    public static class Totals {
        public final int calories, carbs, protein, fat;

        Totals(List<LoggedMeal> meals) {
            double k = 0, c = 0, p = 0, f = 0;
            for (LoggedMeal m : meals) {
                k += m.getTotalCalories();
                c += m.getTotalCarbs();
                p += m.getTotalProtein();
                f += m.getTotalFat();
            }
            calories = (int) Math.round(k);
            carbs = (int) Math.round(c);
            protein = (int) Math.round(p);
            fat = (int) Math.round(f);
        }
    }

    private final TextFileStore store;
    private final ProgressService progress;

    public NutritionService(TextFileStore store, ProgressService progress) {
        this.store = store;
        this.progress = progress;
    }

    // ---------- MEALS ----------
    public List<LoggedMeal> mealsFor(String username, String date) throws IOException {
        List<LoggedMeal> list = new ArrayList<>();
        for (String[] row : store.readAll(MEALS)) {
            if (row[1].equals(username) && row[2].equals(date)) list.add(LoggedMeal.fromFields(row));
        }
        return list;
    }

    public Totals totals(String username, String date) throws IOException {
        return new Totals(mealsFor(username, date));
    }

    public synchronized LoggedMeal addMeal(LoggedMeal meal) throws IOException {
        if (!MEAL_TYPES.contains(meal.getMealType()) && !RAMADAN_MEAL_TYPES.contains(meal.getMealType())) {
            throw new IllegalArgumentException("Unknown meal type.");
        }
        store.append(MEALS, meal);
        syncProgress(meal.getUsername(), meal.getDate());
        return meal;
    }

    public LoggedMeal addFood(String username, String date, FoodItem food, String mealType) throws IOException {
        return addMeal(food.toMeal(username, date, mealType));
    }

    public synchronized void setServings(String username, String id, double servings) throws IOException {
        LoggedMeal meal = find(username, id);
        store.update(MEALS, meal.withServings(servings));
        syncProgress(username, meal.getDate());
    }

    public synchronized void deleteMeal(String username, String id) throws IOException {
        LoggedMeal meal = find(username, id);
        store.delete(MEALS, id);
        syncProgress(username, meal.getDate());
    }

    private LoggedMeal find(String username, String id) throws IOException {
        Optional<String[]> row = store.findByKey(MEALS, id);
        if (row.isEmpty() || !row.get()[1].equals(username)) throw new IllegalArgumentException("Meal not found.");
        return LoggedMeal.fromFields(row.get());
    }

    // ---------- WATER (1 tap = 1 cup) ----------
    public int cups(String username, String date) throws IOException {
        return store.findByKey(HYDRATION, HydrationLog.keyFor(username, date))
                .map(r -> HydrationLog.fromFields(r).getCups()).orElse(0);
    }

    public boolean hasWaterLog(String username, String date) throws IOException {
        return store.findByKey(HYDRATION, HydrationLog.keyFor(username, date)).isPresent();
    }

    /** Adds (+1) or removes (-1) cups. The count never goes below 0. Returns the new count. */
    public synchronized int changeCups(String username, String date, int delta) throws IOException {
        Optional<String[]> row = store.findByKey(HYDRATION, HydrationLog.keyFor(username, date));
        HydrationLog log = row.map(HydrationLog::fromFields).orElseGet(() -> new HydrationLog(username, date, 0));
        log.setCups(log.getCups() + delta);
        if (row.isPresent()) store.update(HYDRATION, log); else store.append(HYDRATION, log);
        syncProgress(username, date);
        return log.getCups();
    }

    // Keep the Progress history in step with the latest totals for that day
    private void syncProgress(String username, String date) throws IOException {
        progress.recordNutrition(username, date, totals(username, date).calories,
                cups(username, date) * HydrationLog.ML_PER_CUP / 1000.0);
    }
}
