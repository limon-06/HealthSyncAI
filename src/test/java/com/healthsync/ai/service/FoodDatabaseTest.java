package com.healthsync.ai.service;

import com.healthsync.ai.storage.TextFileStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class FoodDatabaseTest {
    @TempDir Path directory;

    @Test
    void includesCommonBangladeshiAndInternationalFoods() throws IOException {
        FoodDatabase database = new FoodDatabase(new TextFileStore(directory.toString()));

        assertTrue(database.builtIns().size() >= 80);
        assertTrue(database.match("user", "bhat").isPresent());
        assertTrue(database.match("user", "ruti").isPresent());
        assertTrue(database.match("user", "mach").isPresent());
        assertTrue(database.match("user", "mishti").isPresent());
        assertTrue(database.match("user", "pizza").isPresent());
    }

    @Test
    void taughtFoodsArePrivateAndOverrideTheBuiltInFoodForThatUser() throws IOException {
        FoodDatabase database = new FoodDatabase(new TextFileStore(directory.toString()));
        FoodDatabase.Food taught = new FoodDatabase.Food("biriyani", java.util.List.of("biriyani"),
                "plate", 450, 55, 20, 18, 0, 0);

        database.teach("user_a", taught);

        assertEquals(450, database.match("user_a", "biriyani").orElseThrow().food().calories());
        assertEquals(550, database.match("user_b", "biriyani").orElseThrow().food().calories());
    }
}
