package com.healthsync.ai.service;

import com.healthsync.ai.storage.TextFileStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class FoodParserTest {
    @TempDir Path directory;
    private FoodDatabase database;
    private FoodParser parser;

    @BeforeEach
    void setUp() throws IOException {
        database = new FoodDatabase(new TextFileStore(directory.toString()));
        parser = new FoodParser(database);
    }

    @Test
    void parsesCombinedFoodAndServingCounts() throws IOException {
        FoodParser.ParseResult result = parser.parse("user", "I ate 2 plates rice with chicken");

        assertEquals(2, result.foods().size());
        assertEquals(400, result.foods().get(0).calories());
        assertEquals(165, result.foods().get(1).calories());
        assertTrue(result.unknownFoods().isEmpty());
    }

    @Test
    void parsesWeightsEnglishAndBanglishNumbers() throws IOException {
        assertEquals(330, parser.parse("user", "200g chicken").foods().get(0).calories());
        assertEquals(400, parser.parse("user", "dui plate bhat").foods().get(0).calories());
    }

    @Test
    void parsesEggPluralAndBanana() throws IOException {
        FoodParser.ParseResult eggs = parser.parse("user", "I had 3 eggs");
        FoodParser.ParseResult banana = parser.parse("user", "a banana");

        assertEquals(234, eggs.foods().get(0).calories());
        assertEquals(105, banana.foods().get(0).calories());
    }

    @Test
    void taughtNutritionIsUsedForLaterFoodLogs() throws IOException {
        FoodParser.Teaching lesson = parser.parseTeaching("user",
                "add food biriyani 1 plate 450 kcal protein 20 carbs 55 fat 18");
        database.teach("user", lesson.food());

        FoodParser.FoodLog log = parser.parse("user", "I ate 1 plate biriyani").foods().get(0);

        assertEquals(450, log.calories());
        assertEquals(20, log.protein());
        assertEquals(55, log.carbs());
    }
}
