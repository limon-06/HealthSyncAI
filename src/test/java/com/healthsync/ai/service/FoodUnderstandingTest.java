package com.healthsync.ai.service;

import com.healthsync.ai.storage.TextFileStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class FoodUnderstandingTest {
    @TempDir Path directory;
    private MessageParser parser;

    @BeforeEach
    void setUp() throws IOException {
        FoodDatabase database = new FoodDatabase(new TextFileStore(directory.toString()));
        parser = new MessageParser(new FoodParser(database));
    }

    @Test
    void parsesThirtyFoodUnitFuzzyAndCombinationCases() throws IOException {
        List<Example> examples = List.of(
                new Example("adha plate bhat", List.of("Rice"), List.of(100)),
                new Example("deerh bati dal", List.of("Dal"), List.of(270)),
                new Example("2.5 glass milk", List.of("Milk"), List.of(375)),
                new Example("250 gram chicken", List.of("Chicken breast"), List.of(413)),
                new Example("ek bati dal", List.of("Dal"), List.of(180)),
                new Example("tin piece ruti", List.of("Roti"), List.of(330)),
                new Example("2 plate bhat dal diye", List.of("Rice", "Dal"), List.of(400, 180)),
                new Example("bhat ar murgi", List.of("Rice", "Chicken curry"), List.of(200, 180)),
                new Example("ruti, dal, sobji", List.of("Roti", "Dal", "Mixed vegetables"),
                        List.of(110, 180, 140)),
                new Example("I ate 1 plate byriani", List.of("Biryani"), List.of(550)),
                new Example("I ate 1 bowl khichury", List.of("Khichuri"), List.of(350)),
                new Example("I ate 2 piece murgi", List.of("Chicken curry"), List.of(360)),
                new Example("I ate 1 piece apple", List.of("Apple"), List.of(95)),
                new Example("I ate 1 slice bred", List.of("Bread"), List.of(80)),
                new Example("I ate 1 piece bananna", List.of("Banana"), List.of(105)),
                new Example("I ate 1 bowl daal", List.of("Dal"), List.of(180)),
                new Example("I ate 1 plate rice", List.of("Rice"), List.of(200)),
                new Example("I ate 1 piece samossa", List.of("Samosa"), List.of(180)),
                new Example("I ate 1 piece chiken curry", List.of("Chicken curry"), List.of(180)),
                new Example("I ate 1 piece chikcen curry", List.of("Chicken curry"), List.of(180)),
                new Example("2 cup dudh", List.of("Milk"), List.of(300)),
                new Example("half plate bhat", List.of("Rice"), List.of(100)),
                new Example("1.5 bowl dal", List.of("Dal"), List.of(270)),
                new Example("one glass milk", List.of("Milk"), List.of(150)),
                new Example("2 slice pauruti", List.of("Bread"), List.of(160)),
                new Example("1 piece kola", List.of("Banana"), List.of(105)),
                new Example("1 cup cha chini", List.of("Tea with sugar"), List.of(70)),
                new Example("one bowl shobji", List.of("Mixed vegetables"), List.of(140)),
                new Example("1 bowl chhola", List.of("Chickpeas"), List.of(270)),
                new Example("1 piece dim", List.of("Boiled egg"), List.of(78))
        );

        assertEquals(30, examples.size());
        for (Example example : examples) {
            MessageParser.Result result = parser.parse("user", example.message());
            assertNull(result.clarificationInput(), example.message());
            assertEquals(example.names(), result.actions().stream().map(action -> action.get("name")).toList(),
                    example.message());
            assertEquals(example.calories(), result.actions().stream()
                    .map(action -> ((Number) action.get("calories")).intValue()).toList(), example.message());
        }
    }

    @Test
    void asksBeforeChoosingTiedFoodMatchesAndDoesNotReturnPartialActions() throws IOException {
        MessageParser.Result result = parser.parse("user", "I ate 1 spoon badamm and drank 2 glasses water");
        assertTrue(result.actions().isEmpty());
        assertEquals("badamm", result.clarificationInput());
        assertEquals(2, result.clarificationOptions().size());
        assertTrue(result.clarificationOptions().contains("Almonds"));
        assertTrue(result.clarificationOptions().contains("Peanuts"));
    }

    @Test
    void logsOnlyUniqueFuzzyExerciseNames() throws IOException {
        Map<String, Object> reps = parser.parse("user", "20 ta pushupz dilam").actions().get(0);
        assertEquals("Push-up", reps.get("name"));
        assertEquals(20, reps.get("reps"));

        Map<String, Object> running = parser.parse("user", "raning 20 minutes").actions().get(0);
        assertEquals("Running", running.get("name"));
        assertEquals(20, ((Number) running.get("minutes")).intValue());
    }

    private record Example(String message, List<String> names, List<Integer> calories) { }
}
