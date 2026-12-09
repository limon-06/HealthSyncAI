package com.healthsync.ai.service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Small bounded edit-distance matcher for food and exercise names. */
public final class FuzzyMatcher {
    public record Candidate(String value, int distance) { }

    public List<Candidate> closest(String input, Collection<String> choices) {
        Map<String, Candidate> bestByChoice = new LinkedHashMap<>();
        for (String choice : choices) {
            int distance = distance(input, choice);
            if (distance < 0) continue;
            Candidate previous = bestByChoice.get(choice);
            if (previous == null || distance < previous.distance()) {
                bestByChoice.put(choice, new Candidate(choice, distance));
            }
        }
        List<Candidate> result = new ArrayList<>(bestByChoice.values());
        result.sort(Comparator.comparingInt(Candidate::distance).thenComparing(Candidate::value));
        return List.copyOf(result);
    }

    /** Returns -1 when either value is ineligible or outside the safe threshold. */
    public int distance(String input, String choice) {
        String left = normalized(input);
        String right = normalized(choice);
        if (left.length() < 3 || right.length() < 3
                || containsDigit(left) || containsDigit(right)
                || left.isBlank() || right.isBlank()) return -1;

        int threshold = Math.min(left.length(), right.length()) <= 5 ? 1 : 2;
        if (Math.abs(left.length() - right.length()) > threshold) return -1;
        int result = levenshtein(left, right, threshold);
        return result <= threshold ? result : -1;
    }

    private static int levenshtein(String left, String right, int limit) {
        int[] previous = new int[right.length() + 1];
        int[] current = new int[right.length() + 1];
        for (int j = 0; j <= right.length(); j++) previous[j] = j;

        for (int i = 1; i <= left.length(); i++) {
            current[0] = i;
            for (int j = 1; j <= right.length(); j++) {
                int substitution = previous[j - 1] + (left.charAt(i - 1) == right.charAt(j - 1) ? 0 : 1);
                current[j] = Math.min(Math.min(previous[j] + 1, current[j - 1] + 1), substitution);
            }
            int[] swap = previous;
            previous = current;
            current = swap;
        }
        return previous[right.length()];
    }

    private static String normalized(String value) {
        return TextNormalizer.defaultInstance().normalize(value);
    }

    private static boolean containsDigit(String value) {
        return value.codePoints().anyMatch(Character::isDigit);
    }
}
