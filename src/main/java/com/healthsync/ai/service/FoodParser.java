package com.healthsync.ai.service;

import com.healthsync.ai.util.Json;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Turns a food phrase into deterministic serving estimates using only FoodDatabase. */
public final class FoodParser {
    private static final String NUMBER = "\\d+(?:\\.\\d+)?";
    private static final Set<String> FOOD_UNITS = Set.of(
            "plate", "bowl", "piece", "cup", "glass", "spoon", "slice", "kg", "g", "counter");

    private final FoodDatabase database;
    private final LexiconLoader lexicon;
    private final TextNormalizer normalizer;
    private final Pattern quantityPattern;
    private final Pattern teachingValuePattern;
    private final Pattern macroPattern;
    private final Pattern leadingWordsPattern;

    public FoodParser(FoodDatabase database) {
        this(database, database.lexicon());
    }

    FoodParser(FoodDatabase database, LexiconLoader lexicon) {
        this.database = database;
        this.lexicon = lexicon;
        this.normalizer = new TextNormalizer(lexicon);
        String foodUnits = alternation(canonicalFoodUnits());
        quantityPattern = Pattern.compile("(?i)^\\s*(?<amount>" + NUMBER + ")\\s*(?<unit>"
                + foodUnits + ")?\\s*(?:of)?\\s*$");
        teachingValuePattern = Pattern.compile("(?i)(?<amount>" + NUMBER + ")\\s*(?<unit>"
                + foodUnits + ")?\\s+(?<calories>" + NUMBER + ")\\s*(?:"
                + alternation(lexicon.aliases("intents.txt", "calories")) + ")\\b");
        macroPattern = Pattern.compile("(?i)\\b(?<macro>" + alternation(macroAliases())
                + ")\\s*(?<amount>" + NUMBER + ")");
        leadingWordsPattern = Pattern.compile("(?iu)\\b(?:" + alternation(leadingWords()) + ")\\b");
    }

    public record FoodLog(FoodDatabase.Food food, String quantity, double calories,
                          double carbs, double protein, double fat) { }
    public record ParseResult(List<FoodLog> foods, List<String> unknownFoods,
                              String clarificationInput, List<String> clarificationOptions) {
        public ParseResult {
            foods = List.copyOf(foods);
            unknownFoods = List.copyOf(unknownFoods);
            clarificationOptions = List.copyOf(clarificationOptions);
        }

        public ParseResult(List<FoodLog> foods, List<String> unknownFoods) {
            this(foods, unknownFoods, null, List.of());
        }
    }
    public record Teaching(FoodDatabase.Food food) { }

    public boolean recognizes(String username, String text) throws IOException {
        return !database.matches(username, text).isEmpty()
                || database.fuzzyMatch(username, unknownName(text)).isPresent();
    }

    public ParseResult parse(String username, String clause) throws IOException {
        if (clause == null || clause.isBlank()) return new ParseResult(List.of(), List.of());
        String normalized = normalizer.normalize(clause);
        FoodDatabase.Match fullMatch = database.match(username, normalized).orElse(null);
        if (fullMatch != null && FoodDatabase.normalize(fullMatch.alias()).contains(" with ")) {
            return parseParts(username, List.of(normalized));
        }
        String[] parts = normalized.split("(?iu)\\s+(?:" + alternation(lexicon.aliases("fillers.txt", "with"))
                + ")\\s+");
        return parseParts(username, List.of(parts));
    }

    public Teaching parseTeaching(String username, String clause) throws IOException {
        if (clause == null) return null;
        String normalized = normalizer.normalize(clause);
        Matcher values = teachingValuePattern.matcher(normalized);
        if (!values.find()) return null;

        String name = normalized.substring(0, values.start()).trim()
                .replaceFirst("(?iu)^add\\s+food\\s+", "").trim();
        if (name.isBlank()) return null;
        double amount = parseNumber(values.group("amount"));
        double totalCalories = Double.parseDouble(values.group("calories"));
        if (amount <= 0 || totalCalories < 0 || totalCalories > 10000) {
            throw new IllegalArgumentException("Food teaching needs a positive amount and up to 10000 kcal.");
        }

        FoodDatabase.Food builtIn = database.match(username, name).map(FoodDatabase.Match::food).orElse(null);
        String unit = normalizeUnit(values.group("unit"));
        if (unit.isBlank()) unit = builtIn == null ? "plate" : builtIn.unit();
        double carbs = 0, protein = 0, fat = 0;
        Matcher macro = macroPattern.matcher(normalized.substring(values.end()));
        while (macro.find()) {
            double value = Double.parseDouble(macro.group("amount"));
            if (value > 1000) throw new IllegalArgumentException("Food macros must be 1000 g or less.");
            String macroName = lexicon.canonical("intents.txt", macro.group("macro"));
            switch (macroName) {
                case "protein" -> protein = value;
                case "carbs" -> carbs = value;
                case "fat" -> fat = value;
                default -> { }
            }
        }

        FoodDatabase.Food food = new FoodDatabase.Food(name, List.of(name), unit,
                totalCalories / amount, carbs / amount, protein / amount, fat / amount, 0, 0);
        return new Teaching(food);
    }

    public Map<String, Object> toAction(FoodLog log) {
        return Json.map("type", "food", "name", log.food().name(), "quantity", log.quantity(),
                "servings", 1, "calories", Math.round(log.calories()), "carbs", round1(log.carbs()),
                "protein", round1(log.protein()), "fat", round1(log.fat()));
    }

    private ParseResult parseParts(String username, List<String> parts) throws IOException {
        List<FoodLog> foods = new ArrayList<>();
        List<String> unknown = new ArrayList<>();
        for (String sourcePart : parts) {
            String part = sourcePart.trim();
            if (part.isEmpty()) continue;
            List<FoodDatabase.Match> matches = database.matches(username, part);
            if (matches.isEmpty()) {
                String name = unknownName(part);
                Optional<FoodDatabase.FuzzyResult> fuzzy = name.isBlank()
                        ? Optional.empty() : database.fuzzyMatch(username, name);
                if (fuzzy.isPresent() && !fuzzy.get().suggestions().isEmpty()) {
                    return new ParseResult(List.of(), unknown, name, fuzzy.get().suggestions());
                }
                if (fuzzy.isPresent() && fuzzy.get().food() != null) {
                    part = replaceName(part, name, fuzzy.get().food().name());
                    matches = database.matches(username, part);
                }
                if (matches.isEmpty()) {
                    if (!name.isBlank()) unknown.add(name);
                    continue;
                }
            }

            int previousEnd = 0;
            for (FoodDatabase.Match match : matches) {
                String prefix = part.substring(previousEnd, match.start());
                FoodLog log = parseOne(part, match, prefix);
                if (log == null) unknown.add(match.food().name() + " (kcal per 100 g is needed for gram amounts)");
                else foods.add(log);
                previousEnd = match.end();
            }
        }
        return new ParseResult(foods, unknown, null, List.of());
    }

    private FoodLog parseOne(String clause, FoodDatabase.Match match, String prefixText) {
        FoodDatabase.Food food = match.food();
        String prefix = prefixText.trim();
        prefix = leadingWordsPattern.matcher(prefix).replaceAll(" ").trim();
        Matcher quantity = quantityPattern.matcher(prefix);
        double amount = 1;
        String unit = food.unit();
        if (quantity.matches()) {
            amount = parseNumber(quantity.group("amount"));
            String explicitUnit = normalizeUnit(quantity.group("unit"));
            if (!explicitUnit.isBlank() && !explicitUnit.equals("counter")) unit = explicitUnit;
        } else if (!prefix.isBlank()) {
            return null;
        }

        if (amount <= 0 || amount > 1000) return null;
        String displayQuantity;
        double calories, carbs, protein, fat;
        if (unit.equals("g") || unit.equals("kg")) {
            double grams = unit.equals("kg") ? amount * 1000 : amount;
            if (food.kcalPer100g() <= 0 || food.gramsPerUnit() <= 0) return null;
            double factor = grams / food.gramsPerUnit();
            calories = food.kcalPer100g() * grams / 100;
            carbs = food.carbs() * factor;
            protein = food.protein() * factor;
            fat = food.fat() * factor;
            displayQuantity = format(grams) + " g";
        } else {
            calories = food.calories() * amount;
            carbs = food.carbs() * amount;
            protein = food.protein() * amount;
            fat = food.fat() * amount;
            displayQuantity = format(amount) + " " + plural(unit, amount);
        }
        return new FoodLog(food, displayQuantity, calories, carbs, protein, fat);
    }

    private String unknownName(String clause) {
        String cleaned = normalizer.normalize(clause);
        cleaned = leadingWordsPattern.matcher(cleaned).replaceAll(" ").trim();
        cleaned = Pattern.compile("(?iu)\\b(?:" + alternation(lexicon.allAliases("fillers.txt"))
                + ")\\b").matcher(cleaned).replaceAll(" ").trim();
        Matcher quantity = Pattern.compile("(?i)^\\s*(?<amount>" + NUMBER + ")\\s*(?<unit>"
                + alternation(canonicalFoodUnits()) + ")?\\s*(?:of)?\\s*$").matcher(cleaned);
        if (quantity.matches()) return "";
        return cleaned.replaceAll("(?iu)\\b\\d+(?:\\.\\d+)?\\s*(?:" + alternation(canonicalFoodUnits()) + ")\\b", "")
                .replaceAll("(?iu)\\b(?:" + alternation(canonicalFoodUnits()) + ")\\b", "")
                .trim();
    }

    private String replaceName(String text, String name, String replacement) {
        Pattern pattern = Pattern.compile("(?iu)(?<![\\p{L}\\p{N}])" + Pattern.quote(name)
                + "(?![\\p{L}\\p{N}])");
        return pattern.matcher(text).replaceFirst(Matcher.quoteReplacement(replacement));
    }

    private String normalizeUnit(String value) {
        if (value == null || value.isBlank()) return "";
        String normalized = normalizer.normalize(value);
        String canonical = lexicon.canonical("units.txt", normalized);
        return canonical.isBlank() ? normalized : canonical;
    }

    private static String plural(String unit, double amount) {
        if (amount == 1) return unit;
        return switch (unit) {
            case "piece" -> "pieces";
            case "glass" -> "glasses";
            default -> unit + "s";
        };
    }

    static double parseNumber(String value) {
        return Double.parseDouble(TextNormalizer.defaultInstance().normalize(value));
    }

    private static String format(double value) {
        return value == Math.rint(value) ? String.valueOf((long) value) : String.format(Locale.ROOT, "%.1f", value);
    }

    private static double round1(double value) {
        return Math.round(value * 10) / 10.0;
    }

    private List<String> canonicalFoodUnits() {
        return lexicon.entries("units.txt").keySet().stream()
                .filter(FOOD_UNITS::contains).toList();
    }

    private List<String> macroAliases() {
        List<String> aliases = new ArrayList<>();
        for (String macro : List.of("protein", "carbs", "fat")) {
            aliases.addAll(lexicon.aliases("intents.txt", macro));
        }
        return aliases;
    }

    private List<String> leadingWords() {
        LinkedHashSet<String> words = new LinkedHashSet<>(lexicon.aliases("fillers.txt", "ignore"));
        words.addAll(lexicon.aliases("verbs.txt", "food_past"));
        words.addAll(lexicon.aliases("verbs.txt", "food_future"));
        words.addAll(lexicon.aliases("intents.txt", "food_command"));
        words.addAll(lexicon.aliases("fillers.txt", "with"));
        return List.copyOf(words);
    }

    private static String alternation(List<String> values) {
        return values.stream().map(String::trim).filter(value -> !value.isEmpty())
                .sorted((a, b) -> Integer.compare(b.length(), a.length()))
                .map(Pattern::quote).distinct().reduce((a, b) -> a + "|" + b).orElse("(?!)");
    }
}
