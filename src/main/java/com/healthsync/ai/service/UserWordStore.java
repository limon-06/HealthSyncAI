package com.healthsync.ai.service;

import com.healthsync.ai.storage.Storable;
import com.healthsync.ai.storage.TextFileStore;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Stores short, user-owned chat word mappings in the local text-file database. */
final class UserWordStore {
    private static final String FILE = "chat-user-words.txt";
    private static final int MAX_ENTRIES = 200;
    private static final int MAX_TERM_LENGTH = 40;
    private static final Pattern LEARN_COMMAND = Pattern.compile(
            "(?iu)^\\s*(?:learn\\s*:\\s*)?(?<alias>.+?)\\s*(?:=|\\bmeans\\b|\\bmane\\b)\\s*(?<meaning>.+?)\\s*$");
    private static final Pattern CALORIE_NOTE = Pattern.compile(
            "(?iu)^(?<meaning>.+?)\\s+(?<calories>\\d+(?:\\.\\d+)?)\\s*kcal\\s*$");
    private static final Pattern CLAUSE_PUNCTUATION = Pattern.compile("[,;!?\\n]|\\.(?=\\s|$)");
    private static final Pattern NUMERIC_TOKEN = Pattern.compile("\\d+(?:\\.\\d+)?");

    private final TextFileStore store;
    private final Set<String> protectedWords;

    UserWordStore(TextFileStore store) {
        this.store = store;
        this.protectedWords = protectedWords(LexiconLoader.defaultInstance());
    }

    record Entry(String alias, String meaning, String note) { }
    record LearnCommand(String alias, String meaning, String note) { }

    static LearnCommand parseCommand(String text) {
        String cleaned = stripHtml(text);
        Matcher command = LEARN_COMMAND.matcher(cleaned);
        if (!command.matches()) return null;

        String alias = unquote(command.group("alias"));
        String meaning = unquote(command.group("meaning"));
        String note = "";
        Matcher calorie = CALORIE_NOTE.matcher(meaning);
        if (calorie.matches()) {
            meaning = unquote(calorie.group("meaning"));
            double amount = Double.parseDouble(calorie.group("calories"));
            if (!Double.isFinite(amount) || amount > 10000) {
                throw new IllegalArgumentException("The kcal note must be between 0 and 10000.");
            }
            note = format(amount) + " kcal";
        }
        return new LearnCommand(alias, meaning, note);
    }

    synchronized Entry learn(String username, String rawAlias, String rawMeaning, String rawNote)
            throws IOException {
        String alias = normalizeTerm(rawAlias);
        String meaning = normalizeTerm(rawMeaning);
        String note = rawNote == null || rawNote.isBlank() ? "" : normalizeTerm(rawNote);
        if (alias.equals(meaning)) throw new IllegalArgumentException("The word and its meaning must be different.");
        if (isProtected(alias) || isProtected(meaning)) {
            throw new IllegalArgumentException("Numbers, units, and goal words cannot be learned or replaced.");
        }
        if (note.length() > MAX_TERM_LENGTH) throw new IllegalArgumentException("The note is too long.");

        String key = key(username, alias);
        if (store.findByKey(FILE, key).isEmpty() && list(username).size() >= MAX_ENTRIES) {
            throw new IllegalArgumentException("You can learn up to " + MAX_ENTRIES + " words.");
        }
        WordRow row = new WordRow(key, username, alias, meaning, note);
        if (!store.update(FILE, row)) store.append(FILE, row);
        return new Entry(alias, meaning, note);
    }

    synchronized List<Entry> list(String username) throws IOException {
        List<Entry> entries = new ArrayList<>();
        for (String[] row : store.readAll(FILE)) {
            if (row.length >= 5 && row[1].equals(username)) {
                entries.add(new Entry(row[2], row[3], row[4]));
            }
        }
        entries.sort(Comparator.comparing(Entry::alias));
        return List.copyOf(entries);
    }

    synchronized boolean forget(String username, String rawAlias) throws IOException {
        String alias = normalizeTerm(rawAlias);
        return store.delete(FILE, key(username, alias));
    }

    String apply(String username, String text) throws IOException {
        String normalized = normalizePreservingPunctuation(stripHtml(text));
        List<Entry> entries = new ArrayList<>(list(username));
        entries.sort(Comparator.comparingInt((Entry entry) -> entry.alias().length()).reversed());
        if (entries.isEmpty()) return normalized;

        Map<String, String> meanings = new java.util.LinkedHashMap<>();
        StringJoiner alternatives = new StringJoiner("|");
        for (Entry entry : entries) {
            meanings.put(entry.alias(), entry.meaning());
            StringJoiner phrase = new StringJoiner("\\s+");
            for (String word : entry.alias().split("\\s+")) phrase.add(Pattern.quote(word));
            alternatives.add(phrase.toString());
        }
        Pattern aliases = Pattern.compile("(?iu)(?<![\\p{L}\\p{N}])(?<alias>" + alternatives
                + ")(?![\\p{L}\\p{N}])");
        Matcher matcher = aliases.matcher(normalized);
        StringBuffer result = new StringBuffer();
        while (matcher.find()) {
            String meaning = meanings.get(normalizeTerm(matcher.group("alias")));
            matcher.appendReplacement(result, Matcher.quoteReplacement(meaning));
        }
        matcher.appendTail(result);
        return result.toString();
    }

    private static String normalizePreservingPunctuation(String text) {
        Matcher matcher = CLAUSE_PUNCTUATION.matcher(text);
        StringBuilder normalized = new StringBuilder();
        int start = 0;
        while (matcher.find()) {
            normalized.append(TextNormalizer.defaultInstance().normalize(text.substring(start, matcher.start())));
            normalized.append(matcher.group());
            start = matcher.end();
        }
        normalized.append(TextNormalizer.defaultInstance().normalize(text.substring(start)));
        return normalized.toString();
    }

    private String normalizeTerm(String value) {
        String normalized = TextNormalizer.defaultInstance().normalize(stripHtml(value));
        if (normalized.isBlank()) throw new IllegalArgumentException("A learned word cannot be empty.");
        if (normalized.codePointCount(0, normalized.length()) > MAX_TERM_LENGTH) {
            throw new IllegalArgumentException("Learned words and meanings must be 40 characters or fewer.");
        }
        return normalized;
    }

    private boolean isProtected(String value) {
        for (String token : value.split("\\s+")) {
            if (protectedWords.contains(token) || NUMERIC_TOKEN.matcher(token).matches()) return true;
        }
        return false;
    }

    private static Set<String> protectedWords(LexiconLoader lexicon) {
        Set<String> words = new HashSet<>();
        words.addAll(lexicon.allAliases("numbers.txt"));
        words.addAll(lexicon.allAliases("units.txt"));
        for (String key : List.of("goal", "goal_command", "goal_preposition", "calories",
                "water_goal", "sleep_goal", "workout_goal")) {
            words.addAll(lexicon.aliases("intents.txt", key));
        }
        words.addAll(List.of("learn", "forget", "words", "means", "mane"));
        Set<String> normalized = new HashSet<>();
        for (String word : words) normalized.add(TextNormalizer.defaultInstance().normalize(word));
        return Set.copyOf(normalized);
    }

    private static String stripHtml(String value) {
        if (value == null) return "";
        return value.replaceAll("(?is)<[^>]*>", " ").trim();
    }

    private static String unquote(String value) {
        String cleaned = stripHtml(value).trim();
        if (cleaned.length() >= 2 && ((cleaned.startsWith("'") && cleaned.endsWith("'"))
                || (cleaned.startsWith("\"") && cleaned.endsWith("\"")))) {
            return cleaned.substring(1, cleaned.length() - 1).trim();
        }
        return cleaned;
    }

    private static String format(double value) {
        return value == Math.rint(value) ? String.valueOf((long) value) : String.valueOf(value);
    }

    private static String key(String username, String alias) {
        // Include the account so identical learned words remain private between users.
        return username + "::" + alias;
    }

    private record WordRow(String key, String username, String alias, String meaning, String note)
            implements Storable {
        @Override public String getKey() { return key; }

        @Override public String[] toFields() {
            return new String[]{key, username, alias, meaning, note};
        }
    }
}
