package com.healthsync.ai.service;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Cleans Banglish chat text before the rule-based parsers inspect it. */
public final class TextNormalizer {
    private static final TextNormalizer DEFAULT = new TextNormalizer(LexiconLoader.defaultInstance());
    private final List<Replacement> spellings;
    private final List<Replacement> numbers;
    private final List<Replacement> units;

    public TextNormalizer(LexiconLoader lexicon) {
        spellings = replacements(lexicon, "spellings.txt");
        numbers = replacements(lexicon, "numbers.txt");
        units = replacements(lexicon, "units.txt");
    }

    public static TextNormalizer defaultInstance() {
        return DEFAULT;
    }

    public String normalize(String text) {
        if (text == null || text.isBlank()) return "";
        String result = clean(text);
        result = replaceAliases(result, spellings);
        result = replaceAliases(result, numbers);
        result = replaceAliases(result, units);
        return result.trim().replaceAll("\\s+", " ");
    }

    private static List<Replacement> replacements(LexiconLoader lexicon, String file) {
        List<Replacement> replacements = new ArrayList<>();
        for (var entry : lexicon.entries(file).entrySet()) {
            String canonical = entry.getKey();
            for (String alias : entry.getValue()) {
                String normalizedAlias = clean(alias);
                if (!normalizedAlias.isBlank() && !normalizedAlias.equals(canonical)) {
                    replacements.add(new Replacement(phrasePattern(normalizedAlias), canonical,
                            normalizedAlias.length()));
                }
            }
        }
        replacements.sort(Comparator.comparingInt(Replacement::length).reversed());
        return List.copyOf(replacements);
    }

    private static String replaceAliases(String text, List<Replacement> replacements) {
        String result = text;
        for (Replacement replacement : replacements) {
            Matcher matcher = replacement.pattern().matcher(result);
            result = matcher.replaceAll(Matcher.quoteReplacement(replacement.canonical()));
        }
        return result;
    }

    private static Pattern phrasePattern(String phrase) {
        String[] words = phrase.split("\\s+");
        StringBuilder expression = new StringBuilder("(?iu)(?<![\\p{L}\\p{N}])");
        for (int i = 0; i < words.length; i++) {
            if (i > 0) expression.append("\\s+");
            expression.append(Pattern.quote(words[i]));
        }
        expression.append("(?![\\p{L}\\p{N}])");
        return Pattern.compile(expression.toString());
    }

    private static String clean(String text) {
        String source = Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        StringBuilder result = new StringBuilder();
        int[] points = source.codePoints().toArray();
        for (int i = 0; i < points.length; i++) {
            int point = points[i];
            int digit = Character.digit(point, 10);
            if (digit >= 0) {
                result.append((char) ('0' + digit));
            } else if (Character.isLetter(point) || isCombiningMark(point)) {
                result.appendCodePoint(point);
            } else if (Character.isWhitespace(point)) {
                result.append(' ');
            } else if (point == '.' && i > 0 && i + 1 < points.length
                    && Character.digit(points[i - 1], 10) >= 0
                    && Character.digit(points[i + 1], 10) >= 0) {
                result.append('.');
            } else {
                result.append(' ');
            }
        }
        // Keep ordinary double letters (sleep, coffee); collapse elongated chat spellings.
        return result.toString().replaceAll("(?iu)(\\p{L})\\1{2,}", "$1")
                .trim().replaceAll("\\s+", " ");
    }

    private static boolean isCombiningMark(int point) {
        int type = Character.getType(point);
        return type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK
                || type == Character.ENCLOSING_MARK;
    }

    private record Replacement(Pattern pattern, String canonical, int length) { }
}
