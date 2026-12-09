package com.healthsync.ai.service;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class FuzzyMatcherTest {
    private final FuzzyMatcher matcher = new FuzzyMatcher();

    @Test
    void enforcesBoundedEditDistanceAndSkipsNumbersOrShortWords() {
        assertEquals(1, matcher.distance("biryany", "biryani"));
        assertEquals(2, matcher.distance("chikcen curry", "chicken curry"));
        assertEquals(1, matcher.distance("khichury", "khichuri"));
        assertEquals(-1, matcher.distance("push", "pushup"));
        assertEquals(-1, matcher.distance("pi", "pie"));
        assertEquals(-1, matcher.distance("123", "rice"));
        assertEquals(-1, matcher.distance("rice2", "rice"));
        assertEquals(-1, matcher.distance("1.5", "15"));

        List<FuzzyMatcher.Candidate> closest = matcher.closest("biryany", List.of("rice", "biryani"));
        assertEquals(List.of("biryani"), closest.stream().map(FuzzyMatcher.Candidate::value).toList());
    }
}
