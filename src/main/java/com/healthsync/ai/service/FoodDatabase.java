package com.healthsync.ai.service;

import com.healthsync.ai.storage.Storable;
import com.healthsync.ai.storage.TextFileStore;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.StringJoiner;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Local food estimates plus small, username-scoped taught-food records. */
public final class FoodDatabase {
    private static final String FILE = "chat-foods.txt";

    // Nutrition values are rough estimates; portions and recipes vary.
    private static final List<Food> BUILT_INS = List.of(
            food("Rice", "plate", 200, 44, 4, 0.4, 130, 150),
            food("Brown rice", "plate", 215, 45, 5, 1.8, 123, 175),
            food("Roti", "piece", 110, 22, 3.5, 1.2, 297, 37),
            food("Paratha", "piece", 260, 32, 5, 12, 326, 80),
            food("Dal", "bowl", 180, 27, 10, 4, 90, 200),
            food("Khichuri", "plate", 350, 58, 12, 8, 150, 230),
            food("Biryani", "plate", 550, 68, 23, 20, 220, 250),
            food("Chicken curry", "piece", 180, 5, 22, 8, 190, 95),
            food("Beef curry", "bowl", 320, 8, 28, 19, 250, 130),
            food("Fish curry", "piece", 180, 5, 22, 8, 160, 110),
            food("Egg curry", "piece", 150, 5, 8, 10, 155, 95),
            food("Fried egg", "piece", 110, 1, 7, 8, 196, 56),
            food("Alu bhorta", "spoon", 45, 8, 1, 1.2, 100, 45),
            food("Mixed vegetables", "bowl", 140, 20, 5, 5, 70, 200),
            food("Shak", "bowl", 70, 9, 5, 2, 35, 200),
            food("Luchi", "piece", 150, 18, 3, 7, 300, 50),
            food("Mishti doi", "cup", 190, 30, 6, 5, 145, 130),
            food("Plain doi", "cup", 140, 12, 8, 6, 60, 230),
            food("Milk", "glass", 150, 12, 8, 8, 61, 245),
            food("Tea with sugar", "cup", 70, 12, 2, 2, 35, 200),
            food("Tea without sugar", "cup", 5, 1, 0, 0, 2, 200),
            food("Banana", "piece", 105, 27, 1.3, 0.4, 89, 118),
            food("Mango", "piece", 135, 35, 1.1, 0.6, 60, 225),
            food("Apple", "piece", 95, 25, 0.5, 0.3, 52, 182),
            food("Bread", "slice", 80, 15, 3, 1, 265, 30),
            food("Oats", "bowl", 150, 27, 5, 3, 68, 220),
            food("Burger", "piece", 450, 45, 24, 20, 250, 180),
            food("Pizza", "slice", 285, 36, 12, 10, 266, 107),
            food("Fried chicken", "piece", 320, 12, 26, 19, 270, 120),
            food("Noodles", "bowl", 300, 43, 8, 11, 140, 215),
            food("Shingara", "piece", 170, 20, 4, 8, 280, 60),
            food("Samosa", "piece", 180, 22, 4, 9, 300, 60),
            food("Fuchka", "piece", 50, 7, 1, 2, 250, 20),
            food("Chotpoti", "bowl", 280, 45, 12, 6, 125, 225),
            food("Jilapi", "piece", 150, 25, 2, 5, 400, 38),
            food("Rasgulla", "piece", 120, 25, 3, 1, 186, 65),
            food("Mishti", "piece", 140, 27, 3, 3, 300, 47),
            food("Roshmalai", "piece", 180, 24, 6, 7, 220, 82),
            food("Chomchom", "piece", 160, 29, 4, 3, 300, 53),
            food("Pitha", "piece", 170, 32, 4, 3, 210, 80),
            food("Panta bhat", "bowl", 180, 39, 4, 1, 75, 240),
            food("Chicken pulao", "plate", 470, 62, 22, 14, 190, 245),
            food("Beef tehari", "plate", 520, 64, 24, 19, 210, 245),
            food("Haleem", "bowl", 330, 32, 24, 12, 165, 200),
            food("Chicken roll", "piece", 350, 38, 18, 14, 230, 150),
            food("Egg roll", "piece", 300, 34, 11, 13, 250, 120),
            food("Beef kebab", "piece", 190, 4, 18, 12, 250, 76),
            food("Chicken kebab", "piece", 150, 3, 20, 7, 190, 78),
            food("Fish fry", "piece", 230, 10, 22, 12, 220, 105),
            food("Hilsa curry", "piece", 280, 4, 24, 18, 310, 90),
            food("Prawn curry", "bowl", 220, 8, 24, 10, 125, 175),
            food("Grilled chicken", "piece", 190, 0, 30, 7, 165, 115),
            food("Chicken breast", "piece", 165, 0, 31, 4, 165, 100),
            food("Beef steak", "piece", 280, 0, 26, 19, 250, 112),
            food("Fish fillet", "piece", 150, 0, 28, 4, 120, 125),
            food("Lentil soup", "bowl", 160, 25, 10, 3, 75, 210),
            food("Vegetable soup", "bowl", 100, 16, 4, 2, 45, 220),
            food("Salad", "bowl", 80, 14, 3, 2, 35, 230),
            food("Cucumber", "piece", 30, 7, 1, 0.2, 15, 200),
            food("Tomato", "piece", 22, 5, 1, 0.2, 18, 123),
            food("Orange", "piece", 62, 15, 1.2, 0.2, 47, 131),
            food("Guava", "piece", 68, 14, 2.6, 1, 68, 100),
            food("Papaya", "cup", 55, 14, 0.9, 0.2, 43, 140),
            food("Watermelon", "cup", 46, 12, 0.9, 0.2, 30, 150),
            food("Grapes", "cup", 104, 27, 1.1, 0.2, 69, 150),
            food("Pineapple", "cup", 82, 22, 0.9, 0.2, 50, 165),
            food("Dates", "piece", 66, 18, 0.4, 0.1, 282, 23),
            food("Peanuts", "spoon", 90, 3, 4, 8, 567, 16),
            food("Almonds", "piece", 7, 0.3, 0.3, 0.6, 579, 1.2),
            food("Cashews", "piece", 9, 0.5, 0.3, 0.7, 553, 1.6),
            food("Lassi", "glass", 220, 34, 8, 6, 90, 245),
            food("Plain lassi", "glass", 120, 12, 8, 5, 50, 240),
            food("Cheese", "slice", 110, 1, 7, 9, 350, 31),
            food("Butter", "spoon", 102, 0, 0.1, 11.5, 717, 14),
            food("Boiled potato", "piece", 130, 30, 3, 0.2, 87, 150),
            food("Sweet potato", "piece", 112, 26, 2, 0.1, 86, 130),
            food("Boiled egg", "piece", 78, 0.6, 6.3, 5.3, 155, 50),
            food("Omelette", "piece", 160, 2, 10, 12, 190, 84),
            food("Cheese omelette", "piece", 230, 2, 15, 18, 230, 100),
            food("Fried rice", "plate", 380, 55, 10, 13, 180, 210),
            food("Chicken fried rice", "plate", 470, 58, 22, 16, 200, 235),
            food("Rice noodles", "bowl", 190, 42, 3, 1, 110, 175),
            food("Pasta", "bowl", 300, 56, 10, 4, 150, 200),
            food("Spaghetti", "bowl", 320, 62, 11, 2, 158, 203),
            food("Pancake", "piece", 175, 22, 5, 7, 227, 77),
            food("Biscuit", "piece", 55, 8, 1, 2, 480, 11),
            food("Cake", "slice", 260, 36, 4, 12, 350, 74),
            food("Chocolate", "piece", 55, 6, 1, 3.5, 535, 10),
            food("Potato chips", "cup", 150, 15, 2, 10, 536, 28),
            food("Popcorn", "cup", 31, 6, 1, 0.4, 387, 8),
            food("Toast", "slice", 80, 15, 3, 1, 265, 30),
            food("Corn", "piece", 90, 19, 3, 1, 96, 95),
            food("Chickpeas", "bowl", 270, 45, 15, 4, 164, 165),
            food("Mung beans", "bowl", 210, 38, 14, 1, 105, 200),
            food("Peanut butter", "spoon", 95, 3, 4, 8, 588, 16),
            food("Honey", "spoon", 64, 17, 0, 0, 304, 21),
            food("Sugar", "spoon", 49, 13, 0, 0, 387, 13),
            food("Black coffee", "cup", 2, 0, 0.3, 0, 1, 240),
            food("Milk coffee", "cup", 90, 10, 4, 4, 40, 225),
            food("Mango juice", "glass", 160, 39, 1, 0.5, 65, 245),
            food("Coconut water", "glass", 46, 9, 2, 0.5, 19, 240),
            food("Chicken sandwich", "piece", 330, 35, 22, 12, 220, 150),
            food("Tuna sandwich", "piece", 300, 32, 20, 10, 200, 150)
    );

    private final TextFileStore store;
    private final LexiconLoader lexicon;
    private final FuzzyMatcher fuzzyMatcher = new FuzzyMatcher();

    public FoodDatabase(TextFileStore store) {
        this.store = store;
        this.lexicon = LexiconLoader.defaultInstance();
    }

    LexiconLoader lexicon() { return lexicon; }

    public record Food(String name, List<String> aliases, String unit, double calories, double carbs,
                       double protein, double fat, double kcalPer100g, double gramsPerUnit) {
        public Food {
            if (name == null || name.isBlank()) throw new IllegalArgumentException("Food name is required.");
            aliases = aliases == null ? List.of(name) : aliases.stream().filter(a -> a != null && !a.isBlank()).distinct().toList();
            if (unit == null || unit.isBlank()) throw new IllegalArgumentException("Food unit is required.");
            for (double value : new double[]{calories, carbs, protein, fat, kcalPer100g, gramsPerUnit}) {
                if (!Double.isFinite(value) || value < 0) throw new IllegalArgumentException("Food values must be non-negative.");
            }
        }
    }

    public record Match(Food food, String alias, int start, int end) { }
    public record FuzzyResult(Food food, List<String> suggestions, int distance) {
        public FuzzyResult {
            suggestions = List.copyOf(suggestions);
        }
    }
    public record TeachingChange(Food food, Food previousCustomFood) { }

    public List<Food> builtIns() {
        return BUILT_INS;
    }

    public List<Food> all(String username) throws IOException {
        List<Food> foods = new ArrayList<>(customFoods(username));
        foods.addAll(BUILT_INS);
        return List.copyOf(foods);
    }

    public Optional<Match> match(String username, String text) throws IOException {
        Match custom = findMatch(text, customFoods(username));
        return Optional.ofNullable(custom != null ? custom : findMatch(text, BUILT_INS));
    }

    public List<Match> matches(String username, String text) throws IOException {
        List<Food> custom = customFoods(username);
        List<Food> foods = new ArrayList<>(custom);
        foods.addAll(BUILT_INS);
        return findMatches(text, foods, custom.stream().map(food -> normalize(food.name())).collect(java.util.stream.Collectors.toSet()));
    }

    public Optional<FuzzyResult> fuzzyMatch(String username, String text) throws IOException {
        Map<String, Food> foodsByName = new java.util.LinkedHashMap<>();
        for (Food food : customFoods(username)) foodsByName.putIfAbsent(normalize(food.name()), food);
        for (Food food : BUILT_INS) foodsByName.putIfAbsent(normalize(food.name()), food);

        List<RankedFood> ranked = new ArrayList<>();
        for (Food food : foodsByName.values()) {
            List<String> names = new ArrayList<>(food.aliases());
            names.add(food.name());
            int bestDistance = fuzzyMatcher.closest(text, names).stream()
                    .mapToInt(FuzzyMatcher.Candidate::distance).min().orElse(-1);
            if (bestDistance >= 0) ranked.add(new RankedFood(food, bestDistance));
        }
        ranked.sort(Comparator.comparingInt(RankedFood::distance)
                .thenComparing(item -> item.food().name()));
        if (ranked.isEmpty()) return Optional.empty();

        int bestDistance = ranked.get(0).distance();
        List<RankedFood> tied = ranked.stream()
                .filter(item -> item.distance() == bestDistance).toList();
        if (tied.size() > 1) {
            return Optional.of(new FuzzyResult(null,
                    tied.stream().map(item -> item.food().name()).limit(2).toList(), bestDistance));
        }
        return Optional.of(new FuzzyResult(ranked.get(0).food(), List.of(), bestDistance));
    }

    public Optional<Food> customFood(String username, String name) throws IOException {
        String normalized = normalize(name);
        for (Food food : customFoods(username)) {
            if (normalize(food.name()).equals(normalized)) return Optional.of(food);
        }
        return Optional.empty();
    }

    public synchronized TeachingChange teach(String username, Food food) throws IOException {
        String key = key(username, food.name());
        FoodRow row = new FoodRow(key, username, food);
        Food previous = customFood(username, food.name()).orElse(null);
        if (!store.update(FILE, row)) store.append(FILE, row);
        return new TeachingChange(food, previous);
    }

    public synchronized void restoreTeaching(String username, String name, Food previousCustomFood) throws IOException {
        String key = key(username, name);
        if (previousCustomFood == null) {
            store.delete(FILE, key);
        } else {
            FoodRow row = new FoodRow(key, username, previousCustomFood);
            if (!store.update(FILE, row)) store.append(FILE, row);
        }
    }

    public static String normalize(String value) {
        return TextNormalizer.defaultInstance().normalize(value);
    }

    private List<Food> customFoods(String username) throws IOException {
        List<Food> foods = new ArrayList<>();
        for (String[] row : store.readAll(FILE)) {
            if (row.length >= 11 && row[1].equals(username)) foods.add(FoodRow.fromFields(row).food());
        }
        return foods;
    }

    private static Match findMatch(String text, List<Food> foods) {
        List<Match> matches = findMatches(text, foods);
        return matches.isEmpty() ? null : matches.get(0);
    }

    private static List<Match> findMatches(String text, List<Food> foods) {
        return findMatches(text, foods, java.util.Set.of());
    }

    private static List<Match> findMatches(String text, List<Food> foods, java.util.Set<String> customNames) {
        if (text == null || text.isBlank()) return List.of();
        String normalizedText = TextNormalizer.defaultInstance().normalize(text);
        List<Food> ordered = new ArrayList<>(foods);
        ordered.sort(Comparator.comparingInt((Food f) -> f.aliases().stream().mapToInt(String::length).max().orElse(0)).reversed());
        List<Match> candidates = new ArrayList<>();
        for (Food food : ordered) {
            for (String alias : food.aliases()) {
                Matcher matcher = aliasPattern(alias).matcher(normalizedText);
                while (matcher.find()) {
                    candidates.add(new Match(food, alias, matcher.start(), matcher.end()));
                }
            }
            Matcher nameMatcher = aliasPattern(food.name()).matcher(normalizedText);
            while (nameMatcher.find()) {
                candidates.add(new Match(food, food.name(), nameMatcher.start(), nameMatcher.end()));
            }
        }
        candidates.sort(Comparator.comparingInt((Match match) -> match.end() - match.start()).reversed()
                .thenComparingInt(Match::start)
                .thenComparingInt(match -> customNames.contains(normalize(match.food().name())) ? 0 : 1));

        List<Match> selected = new ArrayList<>();
        for (Match candidate : candidates) {
            if (selected.stream().noneMatch(match -> overlaps(match, candidate))) selected.add(candidate);
        }
        selected.sort(Comparator.comparingInt(Match::start));
        return List.copyOf(selected);
    }

    private static boolean overlaps(Match first, Match second) {
        return first.start() < second.end() && second.start() < first.end();
    }

    private static Pattern aliasPattern(String alias) {
        String normalizedAlias = TextNormalizer.defaultInstance().normalize(alias);
        StringJoiner words = new StringJoiner("\\s+");
        for (String word : normalizedAlias.split("\\s+")) words.add(Pattern.quote(word));
        return Pattern.compile("(?iu)(?<![\\p{L}\\p{N}])" + words + "(?![\\p{L}\\p{N}])");
    }

    private static String key(String username, String name) {
        return username + "::" + normalize(name);
    }

    private static Food food(String name, String unit, double calories, double carbs,
                             double protein, double fat, double kcalPer100g, double gramsPerUnit) {
        List<String> aliases = LexiconLoader.defaultInstance().aliases("foods_aliases.txt", name);
        if (aliases.isEmpty()) {
            throw new IllegalStateException("Missing food aliases for built-in food: " + name);
        }

        return new Food(name, aliases, unit, calories, carbs, protein, fat, kcalPer100g, gramsPerUnit);
    }

    private record RankedFood(Food food, int distance) { }

    private record FoodRow(String key, String username, Food food) implements Storable {
        @Override public String getKey() { return key; }

        @Override
        public String[] toFields() {
            return new String[]{key, username, food.name(), String.join(",", food.aliases()), food.unit(),
                    String.valueOf(food.calories()), String.valueOf(food.carbs()), String.valueOf(food.protein()),
                    String.valueOf(food.fat()), String.valueOf(food.kcalPer100g()), String.valueOf(food.gramsPerUnit())};
        }

        static FoodRow fromFields(String[] fields) {
            Food food = new Food(fields[2], List.of(fields[3].split(",")), fields[4],
                    Double.parseDouble(fields[5]), Double.parseDouble(fields[6]), Double.parseDouble(fields[7]),
                    Double.parseDouble(fields[8]), Double.parseDouble(fields[9]), Double.parseDouble(fields[10]));
            return new FoodRow(fields[0], fields[1], food);
        }
    }
}
