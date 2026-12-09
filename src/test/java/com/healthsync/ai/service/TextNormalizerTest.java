package com.healthsync.ai.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TextNormalizerTest {
    private final LexiconLoader lexicon = LexiconLoader.defaultInstance();
    private final TextNormalizer normalizer = new TextNormalizer(lexicon);

    @Test
    void normalizesElongationDigitsPunctuationAndBanglishVariants() {
        assertEquals("khaisi 2 glass", normalizer.normalize("  KHAISIIII!!! ২ glash 😀 "));
        assertEquals("ami 2 plate bhat khaisi",
                normalizer.normalize("Ami dui plet bhaat khaisi"));
        assertEquals("1.5 cup milk", normalizer.normalize("deerh cup dudh"));
    }

    @Test
    void loadsRequiredLexiconsAndGivesClearMissingFileErrors() {
        assertTrue(lexicon.aliases("verbs.txt", "food_future").contains("khabo"));
        assertTrue(lexicon.aliases("numbers.txt", "2").contains("dui"));
        assertTrue(lexicon.aliases("units.txt", "hour").contains("ghonta"));

        ClassLoader emptyLoader = new ClassLoader(null) { };
        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> LexiconLoader.load(emptyLoader));
        assertTrue(error.getMessage().contains("lexicon/verbs.txt"));
    }
}
