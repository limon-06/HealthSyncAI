package com.healthsync.ai.service;

import com.healthsync.ai.external.OpenFoodFactsClient;
import com.healthsync.ai.model.DesiFood;
import com.healthsync.ai.model.FoodItem;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Searches local foods first, then adds online Open Food Facts results when available. */
public final class FoodSearchService {
    private final DesiFoodCatalog desiFoods;
    private final OpenFoodFactsClient openFoodFacts;

    public FoodSearchService(DesiFoodCatalog desiFoods, OpenFoodFactsClient openFoodFacts) {
        this.desiFoods = desiFoods;
        this.openFoodFacts = openFoodFacts;
    }

    public SearchResults search(String query) {
        String q = query == null ? "" : query.trim();
        if (q.isEmpty()) return new SearchResults(List.of(), "none", "");

        List<FoodItem> foods = new ArrayList<>();
        for (DesiFood food : desiFoods.search(q)) foods.add(food.toFoodItem());
        foods.addAll(FoodCatalog.search(q));

        try {
            for (FoodItem food : openFoodFacts.search(q)) foods.add(withSource(food, "off"));
            return new SearchResults(foods, "Open Food Facts", "");
        } catch (IOException e) {
            String notice = e instanceof OpenFoodFactsClient.RateLimitedException
                    ? e.getMessage() : "Could not reach Open Food Facts (check your internet connection).";
            return new SearchResults(foods, "built-in list",
                    notice + " Showing the local food lists instead.");
        }
    }

    private static FoodItem withSource(FoodItem food, String source) {
        return new FoodItem(food.getCode(), food.getName(), food.getBrand(), food.getImageUrl(), food.getServingLabel(),
                food.getKcal(), food.getCarbsG(), food.getProteinG(), food.getFatG(), source, food.getBanglaName());
    }

    public record SearchResults(List<FoodItem> foods, String source, String notice) {
        public SearchResults {
            foods = List.copyOf(foods);
        }
    }
}
