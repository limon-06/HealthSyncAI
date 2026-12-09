package com.healthsync.ai.service;

import com.healthsync.ai.storage.TextFileStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertTrue;

class CorpusTest {
    @TempDir Path directory;

    @Test
    void measuresParserAccuracyAgainstGoldenMessages() throws IOException {
        MessageParser parser = new MessageParser(new FoodParser(
                new FoodDatabase(new TextFileStore(directory.toString()))));
        NaiveBayesIntentClassifier classifier = NaiveBayesIntentClassifier.defaultInstance();
        Map<String, Counts> byIntent = new LinkedHashMap<>();
        int total = 0;
        int passed = 0;

        try (InputStream stream = getClass().getResourceAsStream("/corpus.tsv")) {
            assertTrue(stream != null, "Missing src/test/resources/corpus.tsv");
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                String line;
                int lineNumber = 0;
                while ((line = reader.readLine()) != null) {
                    lineNumber++;
                    if (line.isBlank() || line.startsWith("#")) continue;
                    String[] fields = line.split("\t", -1);
                    assertTrue(fields.length == 7, "Expected 7 TSV columns at corpus line " + lineNumber);

                    String expectedIntent = fields[0];
                    String message = fields[1];
                    int expectedActions = Integer.parseInt(fields[2]);
                    List<String> expectedFoods = values(fields[3]);
                    List<String> expectedQuantities = values(fields[4]);
                    double minCalories = Double.parseDouble(fields[5]);
                    double maxCalories = Double.parseDouble(fields[6]);

                    MessageParser.Result result = parser.parse("corpus-user", message);
                    List<Map<String, Object>> actions = new ArrayList<>(result.actions());
                    actions.addAll(result.plannedActions());
                    if (expectedIntent.equals("QUESTION") || expectedIntent.equals("GREETING")) {
                        assertTrue(actions.isEmpty() && result.teaching() == null,
                                "Question or greeting produced a log at corpus line " + lineNumber + ": " + message);
                    }

                    String actualIntent = inferIntent(result, actions, message, classifier);
                    List<Map<String, Object>> foodActions = actions.stream()
                            .filter(action -> "food".equals(action.get("type"))).toList();
                    List<String> actualFoods = foodActions.stream()
                            .map(action -> String.valueOf(action.get("name"))).toList();
                    List<String> actualQuantities = foodActions.stream()
                            .map(action -> String.valueOf(action.get("quantity"))).toList();
                    double calories = foodActions.stream()
                            .mapToDouble(action -> ((Number) action.get("calories")).doubleValue()).sum();

                    boolean matches = expectedIntent.equals(actualIntent)
                            && expectedActions == actions.size()
                            && expectedFoods.equals(actualFoods)
                            && expectedQuantities.equals(actualQuantities)
                            && calories >= minCalories && calories <= maxCalories;
                    Counts counts = byIntent.computeIfAbsent(expectedIntent, ignored -> new Counts());
                    counts.total++;
                    total++;
                    if (matches) {
                        counts.passed++;
                        passed++;
                    } else {
                        System.out.printf("Corpus line %d expected [%s] actions=%d foods=%s quantities=%s kcal=[%.1f,%.1f]; "
                                        + "got intent=%s actions=%d foods=%s quantities=%s kcal=%.1f notes=%s%n",
                                lineNumber, expectedIntent, expectedActions, expectedFoods, expectedQuantities,
                                minCalories, maxCalories, actualIntent, actions.size(), actualFoods,
                                actualQuantities, calories, result.notes());
                    }
                }
            }
        }

        double accuracy = total == 0 ? 0 : (double) passed / total;
        String report = report(total, passed, byIntent, accuracy);
        System.out.println(report);
        assertTrue(total >= 200, "The golden corpus must contain at least 200 messages.");
        assertTrue(accuracy >= 0.90, report);
    }

    private static String inferIntent(MessageParser.Result result, List<Map<String, Object>> actions,
                                      String message, NaiveBayesIntentClassifier classifier) {
        if (result.question() != null) return "QUESTION";
        if (result.help()) return "HELP";
        if (result.teaching() != null) return "TEACH_FOOD";
        if (!actions.isEmpty()) {
            String type = String.valueOf(actions.get(0).get("type"));
            if (actions.stream().allMatch(action -> type.equals(action.get("type")))) {
                return switch (type) {
                    case "food" -> "FOOD";
                    case "water" -> "WATER";
                    case "workout" -> "WORKOUT";
                    case "sleep" -> "SLEEP";
                    case "goal" -> "GOAL_SET";
                    default -> "OTHER";
                };
            }
            return "MIXED";
        }
        return classifier.classify(message).intent();
    }

    private static List<String> values(String field) {
        return field.equals("-") || field.isBlank() ? List.of() : List.of(field.split(";", -1));
    }

    private static String report(int total, int passed, Map<String, Counts> byIntent, double accuracy) {
        String breakdown = byIntent.entrySet().stream()
                .map(entry -> String.format("%s=%d/%d (%.1f%%)", entry.getKey(),
                        entry.getValue().passed, entry.getValue().total,
                        100.0 * entry.getValue().passed / entry.getValue().total))
                .collect(Collectors.joining(", "));
        return String.format("Golden corpus: total=%d passed=%d failed=%d accuracy=%.1f%%%nPer intent: %s",
                total, passed, total - passed, accuracy * 100, breakdown);
    }

    private static final class Counts {
        private int total;
        private int passed;
    }
}
