package com.healthsync.ai.service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Loads the small, read-only chat word lists once from the classpath. */
public final class LexiconLoader {
    private static final List<String> FILES = List.of(
            "verbs.txt", "numbers.txt", "units.txt", "foods_aliases.txt",
            "exercises.txt", "fillers.txt", "intents.txt", "spellings.txt");
    private static volatile LexiconLoader defaultInstance;

    private final Map<String, Map<String, List<String>>> files;

    private LexiconLoader(ClassLoader loader) {
        Map<String, Map<String, List<String>>> loaded = new LinkedHashMap<>();
        for (String file : FILES) loaded.put(file, read(loader, file));
        files = Collections.unmodifiableMap(loaded);
    }

    /** Returns the startup lexicons; later services share this same loaded instance. */
    public static LexiconLoader defaultInstance() {
        LexiconLoader result = defaultInstance;
        if (result == null) {
            synchronized (LexiconLoader.class) {
                result = defaultInstance;
                if (result == null) {
                    result = new LexiconLoader(LexiconLoader.class.getClassLoader());
                    defaultInstance = result;
                }
            }
        }
        return result;
    }

    /** Makes loader failures testable without changing the app's normal classpath lookup. */
    static LexiconLoader load(ClassLoader loader) {
        return new LexiconLoader(loader);
    }

    public List<String> aliases(String file, String canonical) {
        Map<String, List<String>> entries = entries(file);
        return entries.getOrDefault(key(canonical), List.of());
    }

    public Map<String, List<String>> entries(String file) {
        Map<String, List<String>> result = files.get(file);
        if (result == null) throw new IllegalArgumentException("Unknown lexicon file: " + file);
        return result;
    }

    public List<String> allAliases(String file) {
        LinkedHashSet<String> aliases = new LinkedHashSet<>();
        for (List<String> values : entries(file).values()) aliases.addAll(values);
        return List.copyOf(aliases);
    }

    /** Finds the canonical entry for an alias, ignoring letter case. */
    public String canonical(String file, String alias) {
        String candidate = key(alias);
        for (Map.Entry<String, List<String>> entry : entries(file).entrySet()) {
            for (String value : entry.getValue()) {
                if (key(value).equals(candidate)) return entry.getKey();
            }
        }
        return "";
    }

    public String canonicalDisplay(String file, String alias) {
        String candidate = key(alias);
        for (List<String> values : entries(file).values()) {
            for (String value : values) {
                if (key(value).equals(candidate)) return values.get(0);
            }
        }
        return alias;
    }

    // Each resource uses one canonical=variant1,variant2,... entry per line.
    private static Map<String, List<String>> read(ClassLoader loader, String file) {
        String resource = "lexicon/" + file;
        InputStream stream = loader.getResourceAsStream(resource);
        if (stream == null) {
            throw new IllegalStateException("Required chat lexicon file is missing: " + resource);
        }

        Map<String, List<String>> entries = new LinkedHashMap<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            int lineNumber = 0;
            while ((line = reader.readLine()) != null) {
                lineNumber++;
                String value = line.trim();
                if (value.isEmpty() || value.startsWith("#")) continue;
                int separator = value.indexOf('=');
                if (separator <= 0) throw malformed(resource, lineNumber);

                String canonical = value.substring(0, separator).trim();
                if (canonical.isEmpty()) throw malformed(resource, lineNumber);
                String key = key(canonical);
                if (entries.containsKey(key)) {
                    throw new IllegalStateException("Duplicate lexicon key '" + canonical + "' in "
                            + resource + ":" + lineNumber);
                }

                LinkedHashSet<String> aliases = new LinkedHashSet<>();
                aliases.add(canonical);
                String variants = value.substring(separator + 1).trim();
                if (!variants.isEmpty()) {
                    for (String alias : variants.split(",", -1)) {
                        String cleaned = alias.trim();
                        if (cleaned.isEmpty()) throw malformed(resource, lineNumber);
                        aliases.add(cleaned);
                    }
                }
                entries.put(key, List.copyOf(new ArrayList<>(aliases)));
            }
        } catch (IOException e) {
            throw new IllegalStateException("Could not read chat lexicon file: " + resource, e);
        }
        return Collections.unmodifiableMap(entries);
    }

    private static IllegalStateException malformed(String resource, int lineNumber) {
        return new IllegalStateException("Expected canonical=variant1,variant2,... in "
                + resource + ":" + lineNumber);
    }

    private static String key(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }
}
