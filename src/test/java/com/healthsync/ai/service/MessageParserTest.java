package com.healthsync.ai.service;

import com.healthsync.ai.storage.TextFileStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MessageParserTest {
    @TempDir Path directory;
    private MessageParser parser;

    @BeforeEach
    void setUp() throws IOException {
        FoodDatabase database = new FoodDatabase(new TextFileStore(directory.toString()));
        parser = new MessageParser(new FoodParser(database));
    }

    @Test
    void findsTheFourKindsOfLoggedItemsDeterministically() throws IOException {
        String message = "I ate 2 plates rice with chicken, drank 3 glasses of water, did 10 pushups and slept 7 hours";
        MessageParser.Result first = parser.parse("user", message);
        MessageParser.Result second = parser.parse("user", message);

        assertEquals(first.actions(), second.actions());
        assertEquals(5, first.actions().size());
        assertEquals(List.of("food", "food", "water", "workout", "sleep"),
                first.actions().stream().map(action -> action.get("type")).toList());
    }

    @Test
    void separatesEggAndFruitLogsAndParsesWaterWithGoal() throws IOException {
        assertEquals(2, parser.parse("user", "I had 3 eggs and a banana").actions().size());
        assertEquals(2, parser.parse("user", "I drank 3 glasses of water and set my water goal to 12")
                .actions().size());
    }

    @Test
    void validatesGoalsAndDoesNotMutateForQuestions() throws IOException {
        MessageParser.Result valid = parser.parse("user", "set my calorie goal to 2500");
        MessageParser.Result withoutPreposition = parser.parse("user", "set calorie goal 2500");
        MessageParser.Result invalid = parser.parse("user", "set calorie goal to 50");
        MessageParser.Result question = parser.parse("user", "What should my calorie goal be?");

        assertEquals("goal", valid.actions().get(0).get("type"));
        assertEquals(2500, ((Number) withoutPreposition.actions().get(0).get("value")).doubleValue());
        assertTrue(invalid.actions().isEmpty());
        assertTrue(invalid.notes().get(0).contains("800"));
        assertTrue(question.actions().isEmpty());
        assertNotNull(question.question());
    }

    @Test
    void requestsFoodTeachingAndHandlesUnknownAndEmptyInput() throws IOException {
        MessageParser.Result unknown = parser.parse("user", "I ate dragonfruit");
        MessageParser.Result help = parser.parse("user", "/help");

        assertTrue(unknown.actions().isEmpty());
        assertTrue(unknown.notes().get(0).contains("Teach me"));
        assertTrue(help.help());
        assertTrue(parser.parse("user", null).actions().isEmpty());
        assertTrue(parser.parse("user", "").actions().isEmpty());
        assertTrue(parser.parse("user", "hello").actions().isEmpty());
    }

    @Test
    void theNumberNineIsNotTreatedAsANegation() throws IOException {
        // "noy" means both "nine" and "not" in Bangla; it used to block every message containing 9.
        assertEquals(1, parser.parse("user", "aj 9 glass pani").actions().size());
        assertEquals(1, parser.parse("user", "sleep for 9 hours").actions().size());
        assertEquals(0, parser.parse("user", "I did not drink 3 glasses of water").actions().size());
    }
}
