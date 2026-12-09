package com.healthsync.ai.service;

import com.healthsync.ai.storage.TextFileStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class NaiveBayesIntentClassifierTest {
    @TempDir Path directory;

    @Test
    void stratifiedEightyTwentyHoldoutAccuracyIsAtLeastNinetyPercent() {
        Map<String, List<NaiveBayesIntentClassifier.TrainingExample>> byIntent = new LinkedHashMap<>();
        for (NaiveBayesIntentClassifier.TrainingExample example : NaiveBayesIntentClassifier.loadExamples()) {
            byIntent.computeIfAbsent(example.intent(), ignored -> new ArrayList<>()).add(example);
        }

        List<NaiveBayesIntentClassifier.TrainingExample> training = new ArrayList<>();
        List<NaiveBayesIntentClassifier.TrainingExample> holdout = new ArrayList<>();
        for (Map.Entry<String, List<NaiveBayesIntentClassifier.TrainingExample>> entry : byIntent.entrySet()) {
            List<NaiveBayesIntentClassifier.TrainingExample> examples = entry.getValue();
            assertEquals(40, examples.size(), entry.getKey() + " example count");
            int split = (int) (examples.size() * 0.8);
            training.addAll(examples.subList(0, split));
            holdout.addAll(examples.subList(split, examples.size()));
        }

        NaiveBayesIntentClassifier classifier = new NaiveBayesIntentClassifier(training);
        long correct = holdout.stream()
                .filter(example -> classifier.classify(example.sentence()).intent().equals(example.intent()))
                .count();
        double accuracy = (double) correct / holdout.size();
        System.out.printf(Locale.ROOT, "Intent hold-out accuracy: %.1f%% (%d/%d)%n",
                accuracy * 100, correct, holdout.size());
        assertTrue(accuracy >= 0.90, "Hold-out intent accuracy was " + accuracy);
    }

    @Test
    void classifiesRepresentativeIntentsAndKeepsQuestionsReadOnly() throws Exception {
        NaiveBayesIntentClassifier classifier = NaiveBayesIntentClassifier.defaultInstance();
        assertEquals("FOOD", classifier.classify("ami dui plate bhat khaisi").intent());
        assertEquals("WATER", classifier.classify("2 glass pani khailam").intent());
        assertEquals("WORKOUT", classifier.classify("20 ta pushup dilam").intent());
        assertEquals("SLEEP", classifier.classify("7 ghonta ghumaisi").intent());
        assertEquals("QUESTION", classifier.classify("aj koto calorie khaisi").intent());

        FoodDatabase database = new FoodDatabase(new TextFileStore(directory.toString()));
        MessageParser parser = new MessageParser(new FoodParser(database));
        MessageParser.Result question = parser.parse("user", "aj koto calorie khaisi");
        assertTrue(question.actions().isEmpty());
        assertNotNull(question.question());
    }

    @Test
    void classifierOnlySuggestsDetailsAndDoesNotInventActions() throws Exception {
        FoodDatabase database = new FoodDatabase(new TextFileStore(directory.toString()));
        List<NaiveBayesIntentClassifier.TrainingExample> examples = new ArrayList<>();
        Map<String, String> intentTokens = Map.of(
                "FOOD", "meal", "WATER", "hydration", "WORKOUT", "movement", "SLEEP", "rest",
                "GOAL_SET", "target", "QUESTION", "question", "TEACH_FOOD", "teach",
                "GREETING", "hello", "HELP", "help", "OTHER", "misc");
        for (Map.Entry<String, String> entry : intentTokens.entrySet()) {
            for (int i = 0; i < 40; i++) {
                examples.add(new NaiveBayesIntentClassifier.TrainingExample(entry.getKey(), entry.getValue()));
            }
        }
        NaiveBayesIntentClassifier classifier = new NaiveBayesIntentClassifier(examples);
        MessageParser parser = new MessageParser(
                new FoodParser(database), LexiconLoader.defaultInstance(), classifier);

        assertTrue(classifier.classify("hydration").confidence() >= 0.75);
        MessageParser.Result incompleteWater = parser.parse("user", "hydration");
        assertTrue(incompleteWater.actions().isEmpty());
        assertTrue(incompleteWater.notes().get(0).toLowerCase(Locale.ROOT).contains("how much water"));

        MessageParser defaultParser = new MessageParser(new FoodParser(database));
        MessageParser.Result lowConfidence = defaultParser.parse("user", "water");
        assertTrue(lowConfidence.actions().isEmpty());
        assertTrue(lowConfidence.notes().get(0).contains("how many"));
        MessageParser.Result unknown = defaultParser.parse("user", "the moon is bright tonight");
        assertTrue(unknown.actions().isEmpty());
        assertTrue(unknown.notes().get(0).startsWith("I did not understand."));
    }
}
