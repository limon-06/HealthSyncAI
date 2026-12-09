package com.healthsync.ai.service;

import com.healthsync.ai.util.Json;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Splits chat text into local logging, goal, question, help and unknown intents. */
public final class MessageParser {
    private static final String NUMBER = "\\d+(?:\\.\\d+)?";
    private static final double CONFIDENT_INTENT = 0.75;
    private static final Pattern PUNCTUATION_SPLIT = Pattern.compile("[,;]|\\.(?=\\s|$)");

    private final FoodParser foods;
    private final LexiconLoader lexicon;
    private final TextNormalizer normalizer;
    private final NaiveBayesIntentClassifier classifier;
    private final FuzzyMatcher fuzzyMatcher = new FuzzyMatcher();
    private final Pattern conjunctionSplit;
    private final Pattern goal;
    private final Pattern water;
    private final Pattern waterReversed;
    private final Pattern repWorkout;
    private final Pattern fuzzyRepWorkout;
    private final Pattern workoutActivity;
    private final Pattern activityMeasure;
    private final Pattern sleepBefore;
    private final Pattern sleepAfter;
    private final Pattern teachingWord;
    private final Pattern questionStart;
    private final Pattern commandVerb;

    public MessageParser(FoodParser foods) {
        this(foods, LexiconLoader.defaultInstance(), NaiveBayesIntentClassifier.defaultInstance());
    }

    MessageParser(FoodParser foods, LexiconLoader lexicon) {
        this(foods, lexicon, NaiveBayesIntentClassifier.defaultInstance());
    }

    MessageParser(FoodParser foods, LexiconLoader lexicon, NaiveBayesIntentClassifier classifier) {
        this.foods = foods;
        this.lexicon = lexicon;
        this.classifier = classifier;
        this.normalizer = new TextNormalizer(lexicon);

        conjunctionSplit = Pattern.compile("(?iu)\\s+(?:" + alternation(conjunctions()) + ")\\s+");
        String waterWords = alternation(lexicon.aliases("intents.txt", "water"));
        String glassCup = alternation(concat(lexicon.aliases("units.txt", "glass"),
                lexicon.aliases("units.txt", "cup")));
        String goalWords = alternation(lexicon.aliases("intents.txt", "goal"));
        String goalTypes = alternation(concat(lexicon.aliases("intents.txt", "calories"),
                lexicon.aliases("intents.txt", "water_goal"),
                lexicon.aliases("intents.txt", "sleep_goal"),
                lexicon.aliases("intents.txt", "workout_goal")));
        String goalPrepositions = alternation(lexicon.aliases("intents.txt", "goal_preposition"));
        goal = Pattern.compile("(?iu)\\b(?<type>" + goalTypes + ")\\b.*?\\b(?:" + goalWords
                + ")\\b\\s*(?:(?:" + goalPrepositions + ")\\s*)?(?<value>" + NUMBER + ")");
        water = Pattern.compile("(?iu)\\b(?<amount>" + NUMBER + ")\\s*(?<unit>" + glassCup
                + ")\\s*(?:of\\s*)?(?<water>" + waterWords + ")\\b");
        waterReversed = Pattern.compile("(?iu)\\b(?<water>" + waterWords + ")\\s*(?<amount>"
                + NUMBER + ")\\s*(?<unit>" + glassCup + ")?\\b");

        String repExercises = alternation(concat(lexicon.aliases("exercises.txt", "Push-up"),
                lexicon.aliases("exercises.txt", "Squat"), lexicon.aliases("exercises.txt", "Sit-up")));
        String counter = alternation(lexicon.aliases("units.txt", "counter"));
        repWorkout = Pattern.compile("(?iu)\\b(?<amount>" + NUMBER + ")\\s*(?:(?:" + counter
                + ")\\s*)?(?<exercise>" + repExercises + ")\\b");
        fuzzyRepWorkout = Pattern.compile("(?iu)\\b(?<amount>" + NUMBER + ")\\s*(?:(?:" + counter
                + ")\\s*)?(?<exercise>[\\p{L}][\\p{L}-]*)\\b");
        workoutActivity = Pattern.compile("(?iu)\\b(?<exercise>" + alternation(timedExercises()) + ")\\b");
        activityMeasure = Pattern.compile("(?iu)\\b(?<amount>" + NUMBER + ")\\s*(?<unit>"
                + alternation(concat(lexicon.aliases("units.txt", "minute"),
                lexicon.aliases("units.txt", "km"))) + ")\\b");

        String sleepWords = alternation(concat(lexicon.aliases("intents.txt", "sleep"),
                lexicon.aliases("verbs.txt", "sleep_past"),
                lexicon.aliases("verbs.txt", "sleep_future")));
        String hours = alternation(lexicon.aliases("units.txt", "hour"));
        sleepBefore = Pattern.compile("(?iu)\\b(?:" + sleepWords + ")\\s*(?:for\\s*)?(?<amount>"
                + NUMBER + ")\\s*(?<unit>" + hours + ")\\b");
        sleepAfter = Pattern.compile("(?iu)\\b(?<amount>" + NUMBER + ")\\s*(?<unit>" + hours
                + ")\\s*(?:of\\s*)?(?:" + sleepWords + ")\\b");
        teachingWord = Pattern.compile("(?iu)^\\s*(?:" + alternation(
                lexicon.aliases("intents.txt", "food_teach")) + ")\\b");
        questionStart = Pattern.compile("(?iu)^\\s*(?:" + alternation(
                lexicon.aliases("intents.txt", "question")) + ")\\b");
        commandVerb = Pattern.compile("(?iu)\\b(?:" + alternation(allVerbAliases()) + ")\\b");
    }

    public record Result(List<Map<String, Object>> actions, List<Map<String, Object>> plannedActions,
                         List<String> notes, String question, boolean help, FoodParser.Teaching teaching,
                         String clarificationInput, List<String> clarificationOptions) {
        public Result {
            actions = List.copyOf(actions);
            plannedActions = List.copyOf(plannedActions);
            notes = List.copyOf(notes);
            clarificationOptions = List.copyOf(clarificationOptions);
        }
    }

    public Result parse(String username, String message) throws IOException {
        if (message == null || message.isBlank()) {
            return new Result(List.of(), List.of(), List.of(unknownMessage()),
                    null, false, null, null, List.of());
        }
        String text = normalizer.normalize(message);
        if (matchesAny(text, lexicon.aliases("intents.txt", "help"))) {
            return new Result(List.of(), List.of(), List.of(), null, true, null, null, List.of());
        }

        List<String> clauses = splitClauses(message);
        if (message.contains("?") || clauses.stream().anyMatch(clause -> isQuestion(clause)
                || isConfidentQuestion(clause))) {
            return new Result(List.of(), List.of(), List.of(), text, false, null, null, List.of());
        }

        List<Map<String, Object>> actions = new ArrayList<>();
        List<Map<String, Object>> plannedActions = new ArrayList<>();
        List<String> notes = new ArrayList<>();
        FoodParser.Teaching teaching = null;
        for (String clause : clauses) {
            String value = clause.trim();
            if (value.isEmpty()) continue;
            NaiveBayesIntentClassifier.Prediction prediction = classifier.classify(value);
            if (hasNegation(value)) {
                notes.add("I didn't log \"" + value + "\" because it includes a negation.");
                continue;
            }

            if (isTeaching(value)) {
                if (!agrees(prediction, "TEACH_FOOD")) {
                    notes.add("I couldn't safely recognize that as a food lesson. Please restate the food and its calories.");
                    continue;
                }
                try {
                    teaching = foods.parseTeaching(username, value);
                    if (teaching == null) notes.add("I couldn't read that food lesson. Include a serving and kcal amount.");
                } catch (IllegalArgumentException e) {
                    notes.add(e.getMessage());
                }
                continue;
            }

            List<Map<String, Object>> clauseActions = new ArrayList<>();
            List<String> clauseNotes = new ArrayList<>();
            Matcher goalMatch = goal.matcher(value);
            if (goalMatch.find() && hasGoalCommand(value)) {
                if (agrees(prediction, "GOAL_SET")) {
                    addGoal(goalMatch.group("type"), goalMatch.group("value"), clauseActions, clauseNotes);
                } else {
                    clauseNotes.add("I couldn't safely recognize that as a goal change. Restate the goal and target amount.");
                }
                addClauseResult(value, clauseActions, clauseNotes, actions, plannedActions, notes);
                continue;
            }

            if (containsWater(value)) {
                if (agrees(prediction, "WATER")) parseWater(value, clauseActions, clauseNotes);
                else clauseNotes.add("I couldn't safely identify that as a water entry. Please clarify the amount.");
                addClauseResult(value, clauseActions, clauseNotes, actions, plannedActions, notes);
                continue;
            }

            if (parseSleep(value, clauseActions, clauseNotes)) {
                if (!agrees(prediction, "SLEEP")) {
                    clauseActions.clear();
                    clauseNotes.clear();
                    clauseNotes.add("I couldn't safely identify that as a sleep entry. Please clarify the hours.");
                }
                addClauseResult(value, clauseActions, clauseNotes, actions, plannedActions, notes);
                continue;
            }
            ParseOutcome workout = parseWorkout(value, clauseActions, clauseNotes);
            if (workout.handled()) {
                if (!agrees(prediction, "WORKOUT")) {
                    clauseActions.clear();
                    clauseNotes.clear();
                    clauseNotes.add("I couldn't safely identify that as a workout. Please clarify the exercise and amount.");
                    addClauseResult(value, clauseActions, clauseNotes, actions, plannedActions, notes);
                    continue;
                }
                if (!workout.clarificationOptions().isEmpty()) {
                    return new Result(List.of(), List.of(), List.of(), null, false, null,
                            workout.clarificationInput(), workout.clarificationOptions());
                }
                addClauseResult(value, clauseActions, clauseNotes, actions, plannedActions, notes);
                continue;
            }

            boolean foodIntent = hasFoodCommand(value) || foods.recognizes(username, value);
            if (foodIntent) {
                if (!agrees(prediction, "FOOD")) {
                    notes.add("I couldn't safely identify that as a food entry. Please clarify what you ate.");
                    continue;
                }
                FoodParser.ParseResult parsed = foods.parse(username, value);
                if (!parsed.clarificationOptions().isEmpty()) {
                    return new Result(List.of(), List.of(), List.of(), null, false, null,
                            parsed.clarificationInput(), parsed.clarificationOptions());
                }
                for (FoodParser.FoodLog log : parsed.foods()) clauseActions.add(foods.toAction(log));
                for (String unknown : parsed.unknownFoods()) {
                    if (unknown.contains("(kcal per 100 g is needed")) {
                        String name = unknown.replace(" (kcal per 100 g is needed for gram amounts)", "");
                        clauseNotes.add("I know " + name + " by serving, but need its kcal per 100 g before logging a gram amount.");
                    } else {
                        clauseNotes.add("I don't know \"" + unknown + "\" yet. Teach me with: add food " + unknown
                                + " 1 plate 200 kcal protein 10 carbs 20 fat 5.");
                    }
                }
                if (parsed.foods().isEmpty() && parsed.unknownFoods().isEmpty()) {
                    clauseNotes.add("What food and serving should I log? Example: I ate 1 plate bhat.");
                }
                addClauseResult(value, clauseActions, clauseNotes, actions, plannedActions, notes);
                continue;
            }

            String fallback = fallbackNote(prediction);
            if (prediction.intent().equals("HELP") && prediction.confidence() >= CONFIDENT_INTENT) {
                return new Result(List.of(), List.of(), notes, null, true, null, null, List.of());
            }
            if (prediction.intent().equals("QUESTION")) {
                return new Result(List.of(), List.of(), notes, text, false, null, null, List.of());
            }
            notes.add(fallback);
        }
        return new Result(actions, plannedActions, notes, null, false, teaching, null, List.of());
    }

    private boolean agrees(NaiveBayesIntentClassifier.Prediction prediction, String expected) {
        // The confidence threshold is only for classifier-only suggestions; matching rules can proceed.
        return prediction.intent().equals(expected);
    }

    private boolean isConfidentQuestion(String clause) {
        NaiveBayesIntentClassifier.Prediction prediction = classifier.classify(clause);
        return prediction.intent().equals("QUESTION") && prediction.confidence() >= CONFIDENT_INTENT;
    }

    private String fallbackNote(NaiveBayesIntentClassifier.Prediction prediction) {
        if (prediction.confidence() < CONFIDENT_INTENT) return unknownMessage();
        return switch (prediction.intent()) {
            case "FOOD" -> "What food and serving should I log? Example: I ate 1 plate bhat.";
            case "WATER" -> "How much water should I log? Example: drank 2 glasses of water.";
            case "WORKOUT" -> "Which exercise and amount should I log? Example: did 10 pushups.";
            case "SLEEP" -> "How many hours should I log? Example: slept 7 hours.";
            case "GOAL_SET" -> "Which goal and target amount should I set? Example: set my water goal to 8 cups.";
            case "TEACH_FOOD" -> "Which food should I learn? Include a serving and calorie amount.";
            case "GREETING" -> "Hi! I can help track food, water, workouts, sleep, and goals.";
            default -> unknownMessage();
        };
    }

    private static String unknownMessage() {
        return "I did not understand. Try: I ate 1 plate bhat; drank 2 glasses water; slept 7 hours.";
    }

    private void addGoal(String rawType, String rawValue, List<Map<String, Object>> actions, List<String> notes) {
        String type = normalizeGoal(rawType);
        double value;
        try {
            value = FoodParser.parseNumber(rawValue);
        } catch (NumberFormatException e) {
            notes.add("I couldn't read that goal amount.");
            return;
        }
        double min = switch (type) {
            case "calories" -> 800;
            case "waterCups" -> 1;
            case "sleepHours" -> 4;
            default -> 5;
        };
        double max = switch (type) {
            case "calories" -> 6000;
            case "waterCups" -> 30;
            case "sleepHours" -> 12;
            default -> 300;
        };
        if (value < min || value > max || (type.equals("calories") || type.equals("waterCups") || type.equals("workoutMinutes"))
                && value != Math.rint(value)) {
            notes.add(goalLabel(type) + " must be between " + format(min) + " and " + format(max)
                    + (type.equals("calories") ? " kcal." : type.equals("waterCups") ? " cups." :
                    type.equals("sleepHours") ? " hours." : " minutes."));
            return;
        }
        actions.add(Json.map("type", "goal", "goalType", type, "value", value));
    }

    private void parseWater(String clause, List<Map<String, Object>> actions, List<String> notes) {
        Matcher match = water.matcher(clause);
        String amountText;
        if (match.find()) {
            amountText = match.group("amount");
        } else {
            match = waterReversed.matcher(clause);
            if (match.find()) amountText = match.group("amount");
            else if (hasAlias("verbs.txt", "drink_past", clause)
                    || hasAlias("verbs.txt", "drink_future", clause)) {
                amountText = "1";
            } else {
                notes.add("Please include how many glasses or cups of water you drank.");
                return;
            }
        }
        double count = FoodParser.parseNumber(amountText);
        if (count < 1 || count > 30 || count != Math.rint(count)) {
            notes.add("Please log between 1 and 30 whole cups of water at a time.");
            return;
        }
        actions.add(Json.map("type", "water", "glasses", (int) count));
    }

    private boolean parseSleep(String clause, List<Map<String, Object>> actions, List<String> notes) {
        Matcher match = sleepBefore.matcher(clause);
        if (!match.find()) {
            match = sleepAfter.matcher(clause);
            if (!match.find()) return false;
        }
        double hours = FoodParser.parseNumber(match.group("amount"));
        if (hours <= 0 || hours > 24) {
            notes.add("Sleep entries must be greater than 0 and no more than 24 hours.");
            return true;
        }
        actions.add(Json.map("type", "sleep", "hours", hours));
        return true;
    }

    private ParseOutcome parseWorkout(String clause, List<Map<String, Object>> actions, List<String> notes) {
        Matcher reps = repWorkout.matcher(clause);
        if (reps.find()) {
            addRepWorkout(reps, actions, notes);
            return ParseOutcome.done();
        }

        Matcher fuzzyReps = fuzzyRepWorkout.matcher(clause);
        if (fuzzyReps.find()) {
            FuzzyExercise result = fuzzyExercise(fuzzyReps.group("exercise"), List.of("Push-up", "Squat", "Sit-up"));
            if (!result.options().isEmpty()) {
                return ParseOutcome.ask(fuzzyReps.group("exercise"), result.options());
            }
            if (result.name() != null) {
                addRepWorkout(fuzzyReps, result.name(), actions, notes);
                return ParseOutcome.done();
            }
        }

        Matcher activity = workoutActivity.matcher(clause);
        Matcher measure = activityMeasure.matcher(clause);
        if (!activity.find()) {
            if (!measure.find()) return ParseOutcome.ignored();
            Matcher words = Pattern.compile("(?iu)[\\p{L}][\\p{L}-]*").matcher(clause);
            while (words.find()) {
                FuzzyExercise result = fuzzyExercise(words.group(), List.of("Running", "Walking",
                        "Cycling", "Plank", "Gym"));
                if (!result.options().isEmpty()) {
                    return ParseOutcome.ask(words.group(), result.options());
                }
                if (result.name() != null) {
                    addTimedWorkout(result.name(), measure, actions, notes);
                    return ParseOutcome.done();
                }
            }
            return ParseOutcome.ignored();
        }
        if (!measure.find()) {
            notes.add("Please include workout minutes, kilometres or repetitions.");
            return ParseOutcome.done();
        }
        String name = lexicon.canonicalDisplay("exercises.txt", activity.group("exercise"));
        addTimedWorkout(name, measure, actions, notes);
        return ParseOutcome.done();
    }

    private void addRepWorkout(Matcher reps, List<Map<String, Object>> actions, List<String> notes) {
        addRepWorkout(reps, lexicon.canonicalDisplay("exercises.txt", reps.group("exercise")), actions, notes);
    }

    private void addRepWorkout(Matcher reps, String name, List<Map<String, Object>> actions, List<String> notes) {
        double amount = FoodParser.parseNumber(reps.group("amount"));
        if (amount < 1 || amount > 10000 || amount != Math.rint(amount)) {
            notes.add("Workout repetitions must be between 1 and 10000 whole reps.");
            return;
        }
        actions.add(Json.map("type", "workout", "name", name, "reps", (int) amount, "minutes", 0, "measure", "reps"));
    }

    private void addTimedWorkout(String name, Matcher measure, List<Map<String, Object>> actions,
                                 List<String> notes) {
        String unit = lexicon.canonical("units.txt", measure.group("unit"));
        double amount = FoodParser.parseNumber(measure.group("amount"));
        if (amount <= 0 || amount > 1000) {
            notes.add("Workout duration or distance must be a positive amount.");
            return;
        }
        actions.add(Json.map("type", "workout", "name", name, "reps", 0,
                "minutes", unit.startsWith("min") ? amount : 0,
                "distance", unit.startsWith("km") || unit.startsWith("kilometer") ? amount : 0,
                "measure", unit.startsWith("min") ? "minutes" : unit.startsWith("km") ? "km" : "reps"));
    }

    private FuzzyExercise fuzzyExercise(String text, List<String> groups) {
        Map<String, Integer> distances = new java.util.LinkedHashMap<>();
        for (String group : groups) {
            for (String alias : lexicon.aliases("exercises.txt", group)) {
                int distance = fuzzyMatcher.distance(text, alias);
                if (distance >= 0) {
                    distances.merge(group, distance, Math::min);
                }
            }
        }
        List<Map.Entry<String, Integer>> ranked = distances.entrySet().stream()
                .sorted(Map.Entry.comparingByValue()).toList();
        if (ranked.isEmpty()) return new FuzzyExercise(null, List.of());
        int best = ranked.get(0).getValue();
        List<String> tied = ranked.stream().filter(entry -> entry.getValue() == best)
                .map(Map.Entry::getKey).limit(2)
                .map(name -> lexicon.canonicalDisplay("exercises.txt", name)).toList();
        return tied.size() > 1
                ? new FuzzyExercise(null, tied)
                : new FuzzyExercise(tied.get(0), List.of());
    }

    private boolean isTeaching(String clause) {
        return teachingWord.matcher(clause).find()
                || hasAlias("intents.txt", "calories", clause) && !commandVerb.matcher(clause).find();
    }

    private boolean hasGoalCommand(String clause) {
        return hasAlias("intents.txt", "goal_command", clause);
    }

    private boolean hasFoodCommand(String clause) {
        return hasAlias("intents.txt", "food_command", clause)
                || hasAlias("verbs.txt", "food_past", clause)
                || hasAlias("verbs.txt", "food_future", clause);
    }

    private boolean containsWater(String clause) {
        return hasAlias("intents.txt", "water", clause)
                || (hasAlias("verbs.txt", "drink_past", clause) || hasAlias("verbs.txt", "drink_future", clause))
                && (hasAlias("units.txt", "glass", clause) || hasAlias("units.txt", "cup", clause));
    }

    private boolean isQuestion(String clause) {
        return questionStart.matcher(clause).find()
                && !(isFuture(clause) && clause.startsWith("will "));
    }

    /**
     * Clauses are already normalized, so "noy"/"নয়" (which also mean nine) have become "9" by now.
     * Negation words that normalize to a number are skipped, otherwise every message with a 9 in it
     * ("aj 9 glass pani") would be rejected as a negation.
     */
    private boolean hasNegation(String clause) {
        List<String> negations = new ArrayList<>();
        for (String alias : lexicon.aliases("fillers.txt", "negation")) {
            if (!normalizer.normalize(alias).matches("\\d+")) negations.add(alias);
        }
        return containsAny(clause, negations);
    }

    private String normalizeGoal(String raw) {
        if (matchesAny(raw, lexicon.aliases("intents.txt", "calories"))) return "calories";
        if (matchesAny(raw, lexicon.aliases("intents.txt", "water_goal"))) return "waterCups";
        if (matchesAny(raw, lexicon.aliases("intents.txt", "sleep_goal"))) return "sleepHours";
        return "workoutMinutes";
    }

    private List<String> splitClauses(String message) {
        List<String> clauses = new ArrayList<>();
        for (String part : PUNCTUATION_SPLIT.split(message)) {
            String normalized = normalizer.normalize(part);
            for (String clause : conjunctionSplit.split(normalized)) {
                if (!clause.isBlank()) clauses.add(clause.trim());
            }
        }
        return clauses;
    }

    private void addClauseResult(String clause, List<Map<String, Object>> clauseActions,
                                 List<String> clauseNotes, List<Map<String, Object>> actions,
                                 List<Map<String, Object>> plannedActions, List<String> notes) {
        if (isFuture(clause) && !clauseActions.isEmpty()) plannedActions.addAll(clauseActions);
        else actions.addAll(clauseActions);
        notes.addAll(clauseNotes);
    }

    private boolean isFuture(String clause) {
        return hasAlias("verbs.txt", "food_future", clause)
                || hasAlias("verbs.txt", "drink_future", clause)
                || hasAlias("verbs.txt", "sleep_future", clause)
                || hasAlias("verbs.txt", "workout_future", clause);
    }

    private boolean hasAlias(String file, String canonical, String text) {
        return containsAny(text, lexicon.aliases(file, canonical));
    }

    private boolean containsAny(String text, List<String> aliases) {
        String normalized = normalizer.normalize(text);
        for (String alias : aliases) {
            String phrase = normalizer.normalize(alias);
            if (phrase.isBlank()) continue;
            if (phrasePattern(phrase).matcher(normalized).find()) return true;
        }
        return false;
    }

    private boolean matchesAny(String text, List<String> aliases) {
        String normalized = normalizer.normalize(text);
        for (String alias : aliases) {
            if (normalizer.normalize(alias).equals(normalized)) return true;
        }
        return false;
    }

    private Pattern phrasePattern(String phrase) {
        String[] words = phrase.split("\\s+");
        StringBuilder expression = new StringBuilder("(?iu)(?<![\\p{L}\\p{N}])");
        for (int i = 0; i < words.length; i++) {
            if (i > 0) expression.append("\\s+");
            expression.append(Pattern.quote(words[i]));
        }
        expression.append("(?![\\p{L}\\p{N}])");
        return Pattern.compile(expression.toString());
    }

    private List<String> timedExercises() {
        List<String> aliases = new ArrayList<>();
        for (String key : List.of("running", "walking", "cycling", "plank", "gym")) {
            aliases.addAll(lexicon.aliases("exercises.txt", key));
        }
        return aliases;
    }

    private List<String> conjunctions() {
        List<String> aliases = new ArrayList<>(lexicon.aliases("fillers.txt", "and"));
        aliases.addAll(lexicon.aliases("fillers.txt", "then"));
        return aliases;
    }

    private List<String> allVerbAliases() {
        List<String> aliases = new ArrayList<>();
        for (List<String> values : lexicon.entries("verbs.txt").values()) aliases.addAll(values);
        aliases.addAll(lexicon.aliases("intents.txt", "goal_command"));
        return aliases;
    }

    @SafeVarargs
    private static List<String> concat(List<String>... groups) {
        List<String> values = new ArrayList<>();
        for (List<String> group : groups) values.addAll(group);
        return values;
    }

    private static String alternation(List<String> values) {
        return values.stream().map(String::trim).filter(value -> !value.isEmpty())
                .sorted((a, b) -> Integer.compare(b.length(), a.length()))
                .map(Pattern::quote).distinct().reduce((a, b) -> a + "|" + b).orElse("(?!)");
    }

    private static String goalLabel(String type) {
        return switch (type) {
            case "calories" -> "Calorie goal";
            case "waterCups" -> "Water goal";
            case "sleepHours" -> "Sleep goal";
            default -> "Workout goal";
        };
    }

    private static String format(double value) {
        return value == Math.rint(value) ? String.valueOf((int) value) : String.valueOf(value);
    }

    private record FuzzyExercise(String name, List<String> options) {
        private FuzzyExercise {
            options = List.copyOf(options);
        }
    }

    private record ParseOutcome(boolean handled, String clarificationInput, List<String> clarificationOptions) {
        private ParseOutcome {
            clarificationOptions = List.copyOf(clarificationOptions);
        }

        private static ParseOutcome done() {
            return new ParseOutcome(true, null, List.of());
        }

        private static ParseOutcome ignored() {
            return new ParseOutcome(false, null, List.of());
        }

        private static ParseOutcome ask(String input, List<String> options) {
            return new ParseOutcome(true, input, options);
        }
    }
}
