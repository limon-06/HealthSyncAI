package com.healthsync.ai.service;

import com.healthsync.ai.storage.TextFileStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class UserWordStoreTest {
    @TempDir Path directory;

    @Test
    void parsesLearningFormsAndAppliesWordsForOnlyOneUser() throws IOException {
        UserWordStore store = new UserWordStore(new TextFileStore(directory.toString()));
        UserWordStore.LearnCommand banglish = UserWordStore.parseCommand("'khaisi' mane 'ate'");
        UserWordStore.LearnCommand food = UserWordStore.parseCommand("learn: pitha = rice cake 120 kcal");
        UserWordStore.LearnCommand english = UserWordStore.parseCommand("x means y");

        assertEquals(new UserWordStore.LearnCommand("khaisi", "ate", ""), banglish);
        assertEquals(new UserWordStore.LearnCommand("pitha", "rice cake", "120 kcal"), food);
        assertEquals(new UserWordStore.LearnCommand("x", "y", ""), english);

        store.learn("user_a", banglish.alias(), banglish.meaning(), banglish.note());
        store.learn("user_a", food.alias(), food.meaning(), food.note());
        assertEquals("ami ate", store.apply("user_a", "ami khaisi"));
        assertEquals("ami khaisi", store.apply("user_b", "ami khaisi"));
        assertEquals(2, store.list("user_a").size());
        assertTrue(store.list("user_b").isEmpty());
    }

    @Test
    void stripsHtmlAndRejectsProtectedWordsAndLongTerms() throws IOException {
        UserWordStore store = new UserWordStore(new TextFileStore(directory.toString()));
        UserWordStore.Entry saved = store.learn("user", "<b>khaisi</b>", "<i>ate</i>", "");

        assertEquals("khaisi", saved.alias());
        assertEquals("ate", saved.meaning());
        assertThrows(IllegalArgumentException.class, () -> store.learn("user", "dui", "ate", ""));
        assertThrows(IllegalArgumentException.class, () -> store.learn("user", "123", "word", ""));
        assertThrows(IllegalArgumentException.class, () -> store.learn("user", "glass", "cup", ""));
        assertThrows(IllegalArgumentException.class, () -> store.learn("user", "calorie goal", "target", ""));
        assertThrows(IllegalArgumentException.class,
                () -> store.learn("user", "word".repeat(11), "meaning", ""));
    }

    @Test
    void enforcesTwoHundredEntriesAndAllowsForgettingOne() throws IOException {
        UserWordStore store = new UserWordStore(new TextFileStore(directory.toString()));
        for (int i = 0; i < 200; i++) store.learn("user", "customword" + i, "meaning" + i, "");

        assertThrows(IllegalArgumentException.class, () -> store.learn("user", "anotherword", "meaning", ""));
        store.learn("user", "customword0", "updated meaning", "");
        assertEquals(200, store.list("user").size());
        assertTrue(store.forget("user", "customword0"));
        store.learn("user", "anotherword", "meaning", "");
        assertEquals(200, store.list("user").size());
    }
}
