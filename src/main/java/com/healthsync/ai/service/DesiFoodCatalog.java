package com.healthsync.ai.service;

import com.healthsync.ai.model.DesiFood;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Loads and searches the read-only Bangladeshi food catalog. */
public final class DesiFoodCatalog {
    private final List<DesiFood> foods;

    public DesiFoodCatalog() {
        this(Path.of("data", "desi-foods.txt"));
    }

    public DesiFoodCatalog(Path path) {
        List<DesiFood> loaded = new ArrayList<>();
        if (!Files.isRegularFile(path)) {
            System.err.println("Warning: desi food catalog not found at " + path + "; continuing without it.");
            foods = List.of();
            return;
        }
        try {
            List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
            for (int i = 0; i < lines.size(); i++) {
                if (lines.get(i).isBlank()) continue;
                try {
                    loaded.add(DesiFood.fromLine(lines.get(i)));
                } catch (IllegalArgumentException e) {
                    System.err.println("Warning: skipping invalid desi food row " + (i + 1) + ": " + e.getMessage());
                }
            }
        } catch (IOException e) {
            System.err.println("Warning: could not read desi food catalog at " + path + ": " + e.getMessage());
        }
        foods = List.copyOf(loaded);
    }

    public List<DesiFood> search(String query) {
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) return all();
        List<DesiFood> matches = new ArrayList<>();
        for (DesiFood food : foods) {
            if (food.getName().toLowerCase(Locale.ROOT).contains(q)
                    || food.getBanglaName().toLowerCase(Locale.ROOT).contains(q)
                    || food.getAliases().stream().anyMatch(alias -> alias.toLowerCase(Locale.ROOT).contains(q))) {
                matches.add(food);
            }
        }
        return matches;
    }

    public List<DesiFood> byTag(String tag) {
        List<DesiFood> matches = new ArrayList<>();
        for (DesiFood food : foods) if (food.hasTag(tag)) matches.add(food);
        return matches;
    }

    public List<DesiFood> byCategory(String category) {
        String value = category == null ? "" : category.trim();
        List<DesiFood> matches = new ArrayList<>();
        for (DesiFood food : foods) if (food.getCategory().equalsIgnoreCase(value)) matches.add(food);
        return matches;
    }

    public List<DesiFood> all() {
        return foods;
    }
}
