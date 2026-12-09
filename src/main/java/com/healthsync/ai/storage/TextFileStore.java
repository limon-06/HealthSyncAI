package com.healthsync.ai.storage;

import java.io.IOException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Simple file database: one record per line, columns separated by "|".
 * Each value is URL-encoded, so a "|" or newline typed by a user can never break the format.
 * Supports the four file operations: read, write (append), update and delete.
 */
public class TextFileStore {
    private static final String SEPARATOR = "|";
    private final Path dir;

    public TextFileStore(String dataDir) throws IOException {
        this.dir = Path.of(dataDir);
        Files.createDirectories(dir);
    }

    // ---------- READ ----------
    public synchronized List<String[]> readAll(String fileName) throws IOException {
        Path file = dir.resolve(fileName);
        List<String[]> rows = new ArrayList<>();
        if (!Files.exists(file)) return rows;

        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            if (line.isBlank()) continue;
            String[] parts = line.split("\\|", -1);
            for (int i = 0; i < parts.length; i++) parts[i] = decode(parts[i]);
            rows.add(parts);
        }
        return rows;
    }

    public synchronized Optional<String[]> findByKey(String fileName, String key) throws IOException {
        for (String[] row : readAll(fileName)) {
            if (row[0].equals(key)) return Optional.of(row);
        }
        return Optional.empty();
    }

    // ---------- WRITE ----------
    public synchronized void append(String fileName, Storable item) throws IOException {
        Files.writeString(dir.resolve(fileName), toLine(item.toFields()) + System.lineSeparator(),
                StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }

    // ---------- UPDATE ----------
    /** Replaces the record whose key matches. Returns false if no such record exists. */
    public synchronized boolean update(String fileName, Storable item) throws IOException {
        List<String[]> rows = readAll(fileName);
        boolean found = false;
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i)[0].equals(item.getKey())) {
                rows.set(i, item.toFields());
                found = true;
            }
        }
        if (found) writeAll(fileName, rows);
        return found;
    }

    /** Updates rows whose leading columns match a compound key, preserving the stored column layout. */
    public synchronized boolean updateByFields(String fileName, String[] keyFields, Storable item) throws IOException {
        if (keyFields == null || keyFields.length == 0) throw new IllegalArgumentException("At least one key field is required.");
        List<String[]> rows = readAll(fileName);
        boolean found = false;
        for (int i = 0; i < rows.size(); i++) {
            String[] row = rows.get(i);
            if (row.length < keyFields.length) continue;
            boolean matches = true;
            for (int field = 0; field < keyFields.length; field++) {
                if (!row[field].equals(keyFields[field])) { matches = false; break; }
            }
            if (matches) {
                rows.set(i, item.toFields());
                found = true;
            }
        }
        if (found) writeAll(fileName, rows);
        return found;
    }

    // ---------- DELETE ----------
    /** Removes the record whose key matches. Returns false if no such record exists. */
    public synchronized boolean delete(String fileName, String key) throws IOException {
        List<String[]> rows = readAll(fileName);
        boolean removed = rows.removeIf(row -> row[0].equals(key));
        if (removed) writeAll(fileName, rows);
        return removed;
    }

    // ---------- helpers ----------
    /**
     * Writes to a temporary file first and then swaps it in, so a crash in the middle
     * of a save can never leave a half-written (corrupted) data file behind.
     */
    private void writeAll(String fileName, List<String[]> rows) throws IOException {
        StringBuilder sb = new StringBuilder();
        for (String[] row : rows) sb.append(toLine(row)).append(System.lineSeparator());
        Path target = dir.resolve(fileName);
        Path temp = dir.resolve(fileName + ".tmp");
        Files.writeString(temp, sb.toString(), StandardCharsets.UTF_8);
        try {
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private String toLine(String[] fields) {
        List<String> encoded = new ArrayList<>();
        for (String f : fields) encoded.add(encode(f));
        return String.join(SEPARATOR, encoded);
    }

    private static String encode(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }

    private static String decode(String value) {
        return URLDecoder.decode(value, StandardCharsets.UTF_8);
    }
}
