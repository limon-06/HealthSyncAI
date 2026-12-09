package com.healthsync.ai.storage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class TextFileStoreTest {
    @TempDir Path directory;

    private record Row(String key, String value) implements Storable {
        @Override public String getKey() { return key; }
        @Override public String[] toFields() { return new String[]{key, value}; }
    }

    @Test
    void readsWritesUpdatesAndDeletes() throws Exception {
        TextFileStore store = new TextFileStore(directory.toString());
        store.append("t.txt", new Row("a", "one | two\nthree"));
        store.append("t.txt", new Row("b", "x"));
        assertEquals("one | two\nthree", store.findByKey("t.txt", "a").orElseThrow()[1]);

        assertTrue(store.update("t.txt", new Row("b", "changed")));
        assertEquals("changed", store.findByKey("t.txt", "b").orElseThrow()[1]);

        assertTrue(store.delete("t.txt", "a"));
        assertTrue(store.findByKey("t.txt", "a").isEmpty());
        assertEquals(1, store.readAll("t.txt").size());
        assertFalse(Files.exists(directory.resolve("t.txt.tmp")), "temporary file should be moved into place");
    }
}
