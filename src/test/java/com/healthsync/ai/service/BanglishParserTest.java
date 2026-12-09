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

class BanglishParserTest {
    @TempDir Path directory;
    private MessageParser parser;

    @BeforeEach
    void setUp() throws IOException {
        FoodDatabase database = new FoodDatabase(new TextFileStore(directory.toString()));
        parser = new MessageParser(new FoodParser(database));
    }

    @Test
    void parsesThirtyFiveBanglishPhrasesWithExactActions() throws IOException {
        List<Expected> examples = List.of(
                food("ami 2 plate bhat khaisi", "Rice", 400),
                food("ami 1 plate bhat kheyechi", "Rice", 200),
                food("dui piece dim khaisi", "Boiled egg", 156),
                food("tin piece kola khaisi", "Banana", 315),
                food("ek piece apel khaisi", "Apple", 95),
                food("dui slice pauruti khaisi", "Bread", 160),
                food("ek bowl dal khaisi", "Dal", 180),
                food("dui piece murgi khaisi", "Chicken curry", 360),
                food("adha cup dudh khaisi", "Milk", 75),
                food("deerh slice bread khaisi", "Bread", 120),
                food("২ plate bhat khaisi", "Rice", 400),
                food("ekta plate bhat khaisi", "Rice", 200),
                water("dui glass pani khailam", 2),
                water("tin glash pani khailam", 3),
                water("4 cup jol kheyechi", 4),
                water("5 glass water drank", 5),
                water("ek cup pani kheyechi", 1),
                water("choy glass pani khailam", 6),
                water("৭ glass পানি", 7),
                water("8 cup jol khailam", 8),
                sleep("7 ghonta ghumaisi", 7, false),
                sleep("ami 6 ghonta ghumalam", 6, false),
                sleep("panch ghonta ghumaisi", 5, false),
                sleep("8 ghonta ghumaisi", 8, false),
                sleep("dui ghonta ghumaisi", 2, false),
                sleep("7 hours slept", 7, false),
                sleep("7 ghonta ghumabo", 7, true),
                workout("20 ta pushup dilam", "Push-up", 20, false),
                workout("10 pushups korlam", "Push-up", 10, false),
                workout("panch ta squat dilam", "Squat", 5, false),
                workout("12 situps dilam", "Sit-up", 12, false),
                workout("7 ta baithak korlam", "Squat", 7, false),
                workout("15 ta push-up korsi", "Push-up", 15, false),
                workout("10 ta sit-up korechi", "Sit-up", 10, false),
                workout("30 ta pushup korbo", "Push-up", 30, true)
        );

        assertEquals(35, examples.size());
        for (Expected example : examples) {
            MessageParser.Result result = parser.parse("banglish_user", example.text());
            List<Map<String, Object>> actual = example.planned()
                    ? result.plannedActions() : result.actions();
            List<Map<String, Object>> other = example.planned()
                    ? result.actions() : result.plannedActions();
            assertEquals(1, actual.size(), example.text());
            assertTrue(other.isEmpty(), example.text());
            Map<String, Object> action = actual.get(0);
            assertEquals(example.type(), action.get("type"), example.text());
            switch (example.type()) {
                case "food" -> {
                    assertEquals(example.name(), action.get("name"), example.text());
                    assertEquals(example.value(), ((Number) action.get("calories")).intValue(), example.text());
                }
                case "water" -> assertEquals(example.value(), action.get("glasses"), example.text());
                case "sleep" -> assertEquals(example.value(), ((Number) action.get("hours")).doubleValue(), example.text());
                case "workout" -> {
                    assertEquals(example.name(), action.get("name"), example.text());
                    assertEquals(example.value(), action.get("reps"), example.text());
                }
                default -> fail("Unexpected expected action type: " + example.type());
            }
        }
    }

    @Test
    void splitsBanglishFoodComboAndPromptsBeforeLoggingFutureFood() throws IOException {
        MessageParser.Result combo = parser.parse("user", "ami 2 plate bhat ar 1 piece murgi khaisi");
        assertEquals(List.of("Rice", "Chicken curry"),
                combo.actions().stream().map(action -> action.get("name")).toList());
        assertEquals(List.of(400, 180), combo.actions().stream()
                .map(action -> ((Number) action.get("calories")).intValue()).toList());

        MessageParser.Result future = parser.parse("user", "ami 1 plate bhat khabo");
        assertTrue(future.actions().isEmpty());
        assertEquals("Rice", future.plannedActions().get(0).get("name"));
    }

    private static Expected food(String text, String name, int calories) {
        return new Expected(text, "food", name, calories, false);
    }

    private static Expected water(String text, int glasses) {
        return new Expected(text, "water", "", glasses, false);
    }

    private static Expected sleep(String text, double hours, boolean planned) {
        return new Expected(text, "sleep", "", hours, planned);
    }

    private static Expected workout(String text, String name, int reps, boolean planned) {
        return new Expected(text, "workout", name, reps, planned);
    }

    private record Expected(String text, String type, String name, Number value, boolean planned) { }
}
