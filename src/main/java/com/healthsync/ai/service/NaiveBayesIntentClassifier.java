package com.healthsync.ai.service;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/*
 * 1. Treat normalized words as bag-of-words features.
 * 2. Add adjacent word pairs to capture short phrases without extra libraries.
 * 3. Count training sentences and features separately for every intent.
 * 4. Estimate each intent prior from its share of training sentences.
 * 5. Estimate feature likelihoods from counts within that intent.
 * 6. Add one to every feature count (Laplace smoothing).
 * 7. Add vocabulary size to the likelihood denominator.
 * 8. Sum log prior and feature log-likelihoods for each intent.
 * 9. Convert scores to normalized probabilities for confidence.
 * 10. Return the best-scoring intent and its confidence to the parser.
 */
public final class NaiveBayesIntentClassifier {
    private static final String RESOURCE = "training/intents.tsv";
    private static final List<String> INTENTS = List.of("FOOD", "WATER", "WORKOUT", "SLEEP",
            "GOAL_SET", "QUESTION", "TEACH_FOOD", "GREETING", "HELP", "OTHER");
    private static final Pattern TOKEN = Pattern.compile("[\\p{L}\\p{N}]+");
    private static volatile NaiveBayesIntentClassifier defaultInstance;

    private final Map<String, Integer> documentCounts = new LinkedHashMap<>();
    private final Map<String, Map<String, Integer>> tokenCounts = new LinkedHashMap<>();
    private final Map<String, Integer> tokenTotals = new LinkedHashMap<>();
    private final Set<String> vocabulary = new HashSet<>();
    private int totalDocuments;

    public record TrainingExample(String intent, String sentence) { }
    public record Prediction(String intent, double confidence) { }

    public NaiveBayesIntentClassifier(List<TrainingExample> examples) {
        for (String intent : INTENTS) {
            documentCounts.put(intent, 0);
            tokenCounts.put(intent, new HashMap<>());
            tokenTotals.put(intent, 0);
        }
        for (TrainingExample example : examples) trainExample(example);
        if (totalDocuments == 0 || vocabulary.isEmpty()) {
            throw new IllegalArgumentException("The intent training set must not be empty.");
        }
    }

    public static NaiveBayesIntentClassifier defaultInstance() {
        NaiveBayesIntentClassifier result = defaultInstance;
        if (result == null) {
            synchronized (NaiveBayesIntentClassifier.class) {
                result = defaultInstance;
                if (result == null) {
                    result = new NaiveBayesIntentClassifier(loadExamples());
                    defaultInstance = result;
                }
            }
        }
        return result;
    }

    public static List<TrainingExample> loadExamples() {
        InputStream stream = NaiveBayesIntentClassifier.class.getClassLoader().getResourceAsStream(RESOURCE);
        if (stream == null) throw new IllegalStateException("Required intent training file is missing: " + RESOURCE);

        List<TrainingExample> examples = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            int lineNumber = 0;
            while ((line = reader.readLine()) != null) {
                lineNumber++;
                if (line.isBlank() || line.startsWith("#")) continue;
                String[] fields = line.split("\t", 2);
                if (fields.length != 2 || fields[0].isBlank() || fields[1].isBlank()) {
                    throw new IllegalStateException("Expected intent<TAB>sentence in " + RESOURCE + ":" + lineNumber);
                }
                examples.add(new TrainingExample(fields[0].trim().toUpperCase(Locale.ROOT), fields[1].trim()));
            }
        } catch (IOException e) {
            throw new IllegalStateException("Could not read intent training file: " + RESOURCE, e);
        }
        return List.copyOf(examples);
    }

    public Prediction classify(String sentence) {
        List<String> words = tokens(sentence);
        if (words.isEmpty()) return new Prediction("OTHER", 0);

        Map<String, Double> scores = new LinkedHashMap<>();
        double maximum = Double.NEGATIVE_INFINITY;
        for (String intent : INTENTS) {
            double score = Math.log((double) documentCounts.get(intent) / totalDocuments);
            Map<String, Integer> counts = tokenCounts.get(intent);
            int denominator = tokenTotals.get(intent) + vocabulary.size();
            for (String word : words) {
                score += Math.log((counts.getOrDefault(word, 0) + 1.0) / denominator);
            }
            scores.put(intent, score);
            maximum = Math.max(maximum, score);
        }

        double total = 0;
        for (double score : scores.values()) total += Math.exp(score - maximum);
        String bestIntent = scores.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey).orElse("OTHER");
        return new Prediction(bestIntent, Math.exp(scores.get(bestIntent) - maximum) / total);
    }

    private void trainExample(TrainingExample example) {
        if (!documentCounts.containsKey(example.intent())) {
            throw new IllegalArgumentException("Unknown intent in training data: " + example.intent());
        }
        List<String> words = tokens(example.sentence());
        if (words.isEmpty()) throw new IllegalArgumentException("Training sentence must contain words.");
        documentCounts.merge(example.intent(), 1, Integer::sum);
        totalDocuments++;
        Map<String, Integer> counts = tokenCounts.get(example.intent());
        for (String word : words) {
            counts.merge(word, 1, Integer::sum);
            tokenTotals.merge(example.intent(), 1, Integer::sum);
            vocabulary.add(word);
        }
    }

    private static List<String> tokens(String sentence) {
        String normalized = TextNormalizer.defaultInstance().normalize(sentence);
        List<String> words = new ArrayList<>();
        Matcher matcher = TOKEN.matcher(normalized);
        while (matcher.find()) words.add(matcher.group());
        List<String> features = new ArrayList<>(words);
        for (int i = 0; i + 1 < words.size(); i++) features.add(words.get(i) + "_" + words.get(i + 1));
        return features;
    }
}
