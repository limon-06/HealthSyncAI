package com.healthsync.ai.service;

import com.healthsync.ai.external.OpenFoodFactsClient;
import com.healthsync.ai.model.DesiFood;
import com.healthsync.ai.model.FoodItem;
import com.healthsync.ai.model.Suggestion;
import com.healthsync.ai.model.UserProfile;

import java.nio.file.Path;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Small command-line check for the catalog row count and macro energy estimates. */
public final class DesiFoodCatalogCheck {
    private DesiFoodCatalogCheck() {}

    public static void main(String[] args) {
        Path path = args.length == 0 ? Path.of("data", "desi-foods.txt") : Path.of(args[0]);
        DesiFoodCatalog catalog = new DesiFoodCatalog(path);
        System.out.println("Loaded " + catalog.all().size() + " desi food rows.");
        int failedSearches = 0;
        failedSearches += checkSearch(catalog, "bhat", "d001");
        failedSearches += checkSearch(catalog, "ভাত", "d001");
        failedSearches += checkSearch(catalog, "dal", "d013");
        failedSearches += checkSearch(catalog, "khichuri", "d005");
        failedSearches += checkSearch(catalog, "fuchka", "d038");
        int failedSuggestions = checkSuggestions(catalog);
        int failedSourceOrder = checkSourceOrder(catalog);
        for (DesiFood food : catalog.all()) {
            double macroKcal = 4 * food.getProtein() + 4 * food.getCarbs() + 9 * food.getFat();
            double difference = Math.abs(food.getKcal() - macroKcal) / Math.max(1, food.getKcal());
            if (difference > 0.15) {
                System.out.printf(Locale.US, "%s | %s: listed %.1f kcal, macros %.1f kcal (%.1f%% difference)%n",
                        food.getId(), food.getName(), food.getKcal(), macroKcal, difference * 100);
            }
        }
        System.out.println("Search checks: " + (5 - failedSearches) + "/5 passed.");
        System.out.println("Suggestion checks: " + (3 - failedSuggestions) + "/3 passed.");
        System.out.println("Source-order check: " + (failedSourceOrder == 0 ? "passed" : "failed"));
        if (failedSearches + failedSuggestions + failedSourceOrder > 0) System.exit(1);
    }

    private static int checkSearch(DesiFoodCatalog catalog, String query, String expectedId) {
        boolean found = catalog.search(query).stream().anyMatch(food -> food.getId().equals(expectedId));
        if (!found) System.err.println("Search check failed for: " + query);
        return found ? 0 : 1;
    }

    private static int checkSuggestions(DesiFoodCatalog catalog) {
        int failed = 0;
        UserProfile loseWeight = profile(UserProfile.GOAL_LOSE_WEIGHT);
        if (!suggestionsMatch(catalog, loseWeight, "breakfast", true)) failed++;
        UserProfile gainMuscle = profile(UserProfile.GOAL_GAIN_MUSCLE);
        if (!suggestionsMatch(catalog, gainMuscle, "breakfast", false)) failed++;
        UserProfile balanced = profile(UserProfile.GOAL_MAINTAIN_WEIGHT);
        if (!suggestionsMatch(catalog, balanced, "lunch", false)) failed++;
        return failed;
    }

    private static UserProfile profile(String goal) {
        return new UserProfile("catalog-check", "", 25, "Male", 170, 65,
                UserProfile.ACTIVITY_MODERATELY_ACTIVE, goal);
    }

    private static boolean suggestionsMatch(DesiFoodCatalog catalog, UserProfile profile,
                                            String mealType, boolean calorieLimited) {
        List<Suggestion> suggestions = SuggestionEngine.foodSuggestions(profile, 1800, 8, catalog, mealType);
        if (suggestions.isEmpty() || !"desi".equals(suggestions.get(0).getFood().getSource())) {
            System.err.println("Desi suggestion ordering check failed for " + profile.getGoal());
            return false;
        }

        boolean localFoodsEnded = false;
        for (Suggestion suggestion : suggestions) {
            FoodItem item = suggestion.getFood();
            if (!"desi".equals(item.getSource())) {
                localFoodsEnded = true;
                continue;
            }
            if (localFoodsEnded) return false;
            DesiFood source = catalog.all().stream()
                    .filter(food -> food.getId().equals(item.getCode())).findFirst().orElse(null);
            if (source == null || !source.hasTag(mealType)) return false;
            if (UserProfile.GOAL_GAIN_MUSCLE.equals(profile.getGoal()) && !source.hasTag("highprotein")) return false;
            if (calorieLimited && (item.getKcal() > 360
                    || !(source.hasTag("lowcal") || source.hasTag("highprotein") || source.hasTag("veg")))) return false;
        }
        return true;
    }

    private static int checkSourceOrder(DesiFoodCatalog catalog) {
        OpenFoodFactsClient online = new OpenFoodFactsClient() {
            @Override
            public List<FoodItem> search(String query) {
                return List.of(new FoodItem("off-check", "Banana Product", "", "", "1 item",
                        90, 23, 1, 0.3, "off", ""));
            }
        };
        List<FoodItem> foods = new FoodSearchService(catalog, online).search("banana").foods();
        List<String> sources = new ArrayList<>();
        for (FoodItem food : foods) sources.add(food.getSource());
        int firstBuiltin = sources.indexOf("builtin");
        int firstOff = sources.indexOf("off");
        if (sources.isEmpty() || !"desi".equals(sources.get(0)) || firstBuiltin < 0
                || firstOff < 0 || firstBuiltin > firstOff) {
            System.err.println("Food source ordering check failed.");
            return 1;
        }

        OpenFoodFactsClient offline = new OpenFoodFactsClient() {
            @Override
            public List<FoodItem> search(String query) throws IOException {
                throw new IOException("offline check");
            }
        };
        FoodSearchService.SearchResults fallback = new FoodSearchService(catalog, offline).search("banana");
        boolean hasOfflineSource = fallback.foods().stream().anyMatch(food -> "off".equals(food.getSource()));
        if (hasOfflineSource || fallback.notice().isBlank()) {
            System.err.println("Offline food source fallback check failed.");
            return 1;
        }
        return 0;
    }
}
