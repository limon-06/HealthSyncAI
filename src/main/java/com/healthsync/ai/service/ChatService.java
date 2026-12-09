package com.healthsync.ai.service;

import com.healthsync.ai.model.*;
import com.healthsync.ai.storage.TextFileStore;
import com.healthsync.ai.util.Json;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The built-in chat agent parses messages locally and saves history in chat-history.txt.
 */
public class ChatService {
    public static final int MAX_LENGTH = 500;      // characters per message
    private static final int MAX_HISTORY_MESSAGES = 50;
    private static final String FILE = "chat-history.txt";
    private static final Pattern QUANTITY_FOLLOW_UP = Pattern.compile(
            "(?iu)^(?:(?:ota|eta)\\s+na\\s+|no\\s+|nah\\s+|not\\s+that\\s+)?"
                    + "(?<amount>\\d+(?:\\.\\d+)?)(?:\\s+(?<unit>counter|piece|plate|bowl|cup|glass|spoon|slice))?$");

    private final TextFileStore store;
    private final ProfileService profiles;
    private final NutritionService nutrition;
    private final WorkoutService workouts;
    private final SleepService sleep;
    private final ProgressService progress;
    private final DesiFoodCatalog desiFoods;
    private final RamadanService ramadan;
    private final FoodDatabase foodDatabase;
    private final MessageParser messageParser;
    private final GoalService goals;
    private final UserWordStore userWords;
    private final RecentActionContext recentActions;
    private final Clock clock;
    private final Map<String, List<Map<String, Object>>> pendingFutureActions = new ConcurrentHashMap<>();
    private final Map<String, PendingClarification> pendingClarifications = new ConcurrentHashMap<>();
    private final Map<String, PendingYesterdayCopy> pendingYesterdayCopies = new ConcurrentHashMap<>();

    public ChatService(TextFileStore store, ProfileService profiles, NutritionService nutrition,
                       WorkoutService workouts, SleepService sleep, ProgressService progress,
                       DesiFoodCatalog desiFoods, RamadanService ramadan, FoodDatabase foodDatabase,
                       MessageParser messageParser, GoalService goals) {
        this(store, profiles, nutrition, workouts, sleep, progress, desiFoods, ramadan, foodDatabase,
                messageParser, goals, new RecentActionContext(), Clock.system(RamadanService.TIME_ZONE));
    }

    ChatService(TextFileStore store, ProfileService profiles, NutritionService nutrition,
                WorkoutService workouts, SleepService sleep, ProgressService progress,
                DesiFoodCatalog desiFoods, RamadanService ramadan, FoodDatabase foodDatabase,
                MessageParser messageParser, GoalService goals, RecentActionContext recentActions, Clock clock) {
        this.store = store;
        this.profiles = profiles;
        this.nutrition = nutrition;
        this.workouts = workouts;
        this.sleep = sleep;
        this.progress = progress;
        this.desiFoods = desiFoods;
        this.ramadan = ramadan;
        this.foodDatabase = foodDatabase;
        this.messageParser = messageParser;
        this.goals = goals;
        this.userWords = new UserWordStore(store);
        this.recentActions = recentActions;
        this.clock = clock;
    }

    // ---------- history ----------
    private List<ChatMessage> all(String username) throws IOException {
        List<ChatMessage> list = new ArrayList<>();
        for (String[] row : store.readAll(FILE)) if (row[1].equals(username)) list.add(ChatMessage.fromFields(row));
        return list;
    }

    /** The last `limit` messages, oldest first. */
    public synchronized List<ChatMessage> history(String username, int limit) throws IOException {
        trimHistory(username);
        List<ChatMessage> list = all(username);
        return list.size() > limit ? new ArrayList<>(list.subList(list.size() - limit, list.size())) : list;
    }

    public synchronized void clear(String username) throws IOException {
        pendingFutureActions.remove(username);
        pendingClarifications.remove(username);
        pendingYesterdayCopies.remove(username);
        recentActions.clear(username);
        for (ChatMessage m : all(username)) store.delete(FILE, m.getId());
    }

    private void trimHistory(String username) throws IOException {
        List<ChatMessage> list = all(username);
        int removeCount = Math.max(0, list.size() - MAX_HISTORY_MESSAGES);
        for (int i = 0; i < removeCount; i++) store.delete(FILE, list.get(i).getId());
    }

    // ---------- sending a message ----------
    public record ChatResult(ChatMessage reply, List<Map<String, Object>> actions) {
        public ChatResult {
            actions = List.copyOf(actions);
        }
    }

    /** Parses a message locally and returns actions for the chat widget to apply through existing APIs. */
    public ChatResult send(String username, String text) throws IOException {
        String question = text == null ? "" : text.trim();
        if (question.length() > MAX_LENGTH) throw new IllegalArgumentException("Message is too long (max " + MAX_LENGTH + " characters).");
        List<Map<String, Object>> actions = new ArrayList<>();
        List<String> notes = new ArrayList<>();
        String replyText;

        String messageToParse = question;
        String contextMessage = question;
        PendingClarification clarification = pendingClarifications.remove(username);
        String clarificationReply = null;
        if (clarification != null) {
            String selected = selectClarification(question, clarification.options());
            if (selected == null) {
                pendingClarifications.put(username, clarification);
                clarificationReply = clarification.prompt();
            } else {
                messageToParse = replaceToken(TextNormalizer.defaultInstance()
                        .normalize(clarification.originalMessage()), clarification.input(), selected);
                contextMessage = messageToParse;
                try {
                    userWords.learn(username, clarification.input(), selected, "");
                    notes.add("I'll remember that " + clarification.input() + " means " + selected + ".");
                } catch (IllegalArgumentException e) {
                    notes.add("I used that choice, but couldn't remember it: " + e.getMessage());
                }
            }
        }

        if (clarificationReply != null) replyText = clarificationReply;
        else replyText = respond(username, contextMessage, messageToParse, actions, notes);

        if (!actions.isEmpty() && actions.stream().noneMatch(ChatService::isContextCommand)) {
            recentActions.remember(username, actions);
        }

        ChatMessage reply = new ChatMessage(username, "model", replyText, "builtin");
        if (!question.isEmpty()) {
            synchronized (this) {
                store.append(FILE, new ChatMessage(username, "user", question, ""));
                store.append(FILE, reply);
                trimHistory(username);
            }
        }
        return new ChatResult(reply, actions);
    }

    private String respond(String username, String question, String messageToParse,
                           List<Map<String, Object>> actions, List<String> notes) throws IOException {
        if (isStopPhrase(question)) {
            pendingFutureActions.remove(username);
            pendingYesterdayCopies.remove(username);
            return "Okay, nothing changed.";
        }

        PendingYesterdayCopy copy = pendingYesterdayCopies.get(username);
        if (copy != null && !clock.instant().isBefore(copy.expiresAt())) {
            pendingYesterdayCopies.remove(username, copy);
            copy = null;
        }
        if (copy != null && isConfirmation(question, "confirm_yes")) {
            pendingYesterdayCopies.remove(username, copy);
            actions.addAll(copy.actions());
            return "Okay, copying yesterday's food now.";
        }
        if (copy != null && isConfirmation(question, "confirm_no")) {
            pendingYesterdayCopies.remove(username, copy);
            return "Okay, I won't copy yesterday's food.";
        }
        if (copy != null) {
            pendingYesterdayCopies.remove(username, copy);
            notes.add("I didn't copy yesterday's food because I didn't receive yes/no.");
        }

        List<Map<String, Object>> pending = pendingFutureActions.remove(username);
        if (pending != null && isConfirmation(question, "confirm_yes")) {
            actions.addAll(pending);
            return "Okay, logging the planned item(s) now.";
        }
        if (pending != null && isConfirmation(question, "confirm_no")) {
            return "Okay, I won't log the planned item(s).";
        }
        if (pending != null) notes.add("I didn't log the planned item because I didn't receive yes/no.");

        String wordReply = respondToWordCommand(username, question);
        if (wordReply != null) return withNotes(notes, wordReply);

        FollowUp followUp = resolveFollowUp(username, question);
        if (followUp != null) {
            actions.addAll(followUp.actions());
            return withNotes(notes, followUp.reply());
        }

        if (isYesterdayCopy(question)) {
            List<Map<String, Object>> yesterday = yesterdayFoodActions(username);
            if (yesterday.isEmpty()) return withNotes(notes, "I couldn't find any food from yesterday to copy.");
            pendingYesterdayCopies.put(username,
                    new PendingYesterdayCopy(clock.instant().plusSeconds(5 * 60), yesterday));
            return withNotes(notes, "I found " + yesterday.size()
                    + " meal(s) from yesterday. Copy them today? (yes/no)");
        }

        MessageParser.Result parsed = messageParser.parse(username, userWords.apply(username, messageToParse));
        actions.addAll(parsed.actions());
        notes.addAll(parsed.notes());
        if (!parsed.clarificationOptions().isEmpty()) {
            PendingClarification pendingQuestion = new PendingClarification(messageToParse,
                    parsed.clarificationInput(), parsed.clarificationOptions());
            pendingClarifications.put(username, pendingQuestion);
            return pendingQuestion.prompt();
        }

        if (!parsed.plannedActions().isEmpty()) {
            pendingFutureActions.put(username, parsed.plannedActions());
            notes.add("Log it now as planned? (yes/no)");
        }
        if (parsed.help()) {
            return notes.isEmpty() ? helpText() : String.join("\n", notes) + "\n" + helpText();
        }
        if (parsed.question() != null) {
            String answer = answerQuestion(username, parsed.question());
            return notes.isEmpty() ? answer : String.join("\n", notes) + "\n" + answer;
        }
        if (parsed.teaching() != null) {
            FoodDatabase.TeachingChange change = foodDatabase.teach(username, parsed.teaching().food());
            actions.add(foodTeachingAction(change));
            notes.add("Learned " + change.food().name() + ". You can log it by name next time.");
        }
        if (!actions.isEmpty()) notes.add(0, actions.size() == 1 ? "Got it! Logging 1 item for you…"
                : "Got it! Logging " + actions.size() + " items for you…");
        if (notes.isEmpty()) notes.add("I didn't understand that. Type /help to see examples.");
        return String.join("\n", notes);
    }

    private String respondToWordCommand(String username, String message) throws IOException {
        String normalized = TextNormalizer.defaultInstance().normalize(message);
        if (normalized.equals("my words")) {
            List<UserWordStore.Entry> words = userWords.list(username);
            if (words.isEmpty()) return "You haven't learned any words yet.";
            StringBuilder reply = new StringBuilder("Your learned words:\n");
            for (UserWordStore.Entry word : words) {
                reply.append("• ").append(word.alias()).append(" = ").append(word.meaning());
                if (!word.note().isBlank()) reply.append(" (").append(word.note()).append(")");
                reply.append('\n');
            }
            return reply.toString().trim();
        }

        Matcher forget = Pattern.compile("(?iu)^forget\\s+(.+)$").matcher(normalized);
        if (forget.matches()) {
            return userWords.forget(username, forget.group(1))
                    ? "Forgot " + forget.group(1) + "."
                    : "I don't have a learned word named " + forget.group(1) + ".";
        }

        UserWordStore.LearnCommand command = UserWordStore.parseCommand(message);
        if (command == null) return null;
        try {
            UserWordStore.Entry saved = userWords.learn(username, command.alias(),
                    command.meaning(), command.note());
            return "Learned " + saved.alias() + " = " + saved.meaning()
                    + (saved.note().isBlank() ? "." : " (" + saved.note() + ").");
        } catch (IllegalArgumentException e) {
            return "I couldn't learn that word: " + e.getMessage();
        }
    }

    private FollowUp resolveFollowUp(String username, String message) {
        String normalized = TextNormalizer.defaultInstance().normalize(message);
        if (isUndoPhrase(normalized)) {
            List<Map<String, Object>> previous = recentActions.get(username);
            if (previous.isEmpty()) return new FollowUp("There is nothing recent to undo.", List.of());
            recentActions.clear(username);
            return new FollowUp("Undoing the last action batch.", List.of(Json.map("type", "undo_last_batch")));
        }

        List<Map<String, Object>> previous = recentActions.get(username);
        if (matchesOneMore(normalized)) {
            Map<String, Object> item = lastRepeatableAction(previous);
            return item == null
                    ? new FollowUp("There is no recent item to repeat.", List.of())
                    : new FollowUp("Adding one more of the last item.", List.of(new LinkedHashMap<>(item)));
        }

        Matcher quantity = QUANTITY_FOLLOW_UP.matcher(normalized);
        if (!quantity.matches()) return null;
        Map<String, Object> food = lastFood(previous);
        if (food == null) return new FollowUp("There is no recent food item to change.", List.of());

        double amount = FoodParser.parseNumber(quantity.group("amount"));
        if (amount <= 0 || amount > 1000) {
            return new FollowUp("Please give a food quantity greater than 0 and no more than 1000.", List.of());
        }
        Map<String, Object> changed = changedQuantity(food, amount, quantity.group("unit"));
        recentActions.remember(username, List.of(changed));
        return new FollowUp("Updating the quantity of the last food item.", List.of(
                Json.map("type", "replace_last_food", "food", changed)));
    }

    private List<Map<String, Object>> yesterdayFoodActions(String username) throws IOException {
        String yesterday = LocalDate.now(clock).minusDays(1).toString();
        List<Map<String, Object>> actions = new ArrayList<>();
        for (LoggedMeal meal : nutrition.mealsFor(username, yesterday)) {
            actions.add(Json.map("type", "food", "name", meal.getFoodName(),
                    "quantity", meal.getServingLabel(), "servings", 1, "mealType", meal.getMealType(),
                    "calories", Math.round(meal.getTotalCalories()),
                    "carbs", round1(meal.getTotalCarbs()), "protein", round1(meal.getTotalProtein()),
                    "fat", round1(meal.getTotalFat())));
        }
        return List.copyOf(actions);
    }

    private static Map<String, Object> changedQuantity(Map<String, Object> original, double amount, String rawUnit) {
        Map<String, Object> changed = new LinkedHashMap<>(original);
        double oldAmount = 1;
        String oldUnit = "serving";
        Matcher oldQuantity = Pattern.compile("^(?<amount>\\d+(?:\\.\\d+)?)\\s*(?<unit>.*)$")
                .matcher(String.valueOf(original.getOrDefault("quantity", "")));
        if (oldQuantity.matches()) {
            oldAmount = Double.parseDouble(oldQuantity.group("amount"));
            if (!oldQuantity.group("unit").isBlank()) oldUnit = oldQuantity.group("unit").trim();
        }

        String unit = rawUnit == null || rawUnit.isBlank() ? singular(oldUnit) : rawUnit;
        if (unit.equals("counter")) unit = "piece";
        changed.put("quantity", format(amount) + " " + plural(unit, amount));
        // Parsed actions hold totals, so adjust their nutrition by the same quantity ratio.
        double ratio = amount / oldAmount;
        changed.put("calories", Math.round(number(original.get("calories")) * ratio));
        changed.put("carbs", round1(number(original.get("carbs")) * ratio));
        changed.put("protein", round1(number(original.get("protein")) * ratio));
        changed.put("fat", round1(number(original.get("fat")) * ratio));
        changed.put("servings", 1);
        return changed;
    }

    private static Map<String, Object> lastFood(List<Map<String, Object>> actions) {
        for (int i = actions.size() - 1; i >= 0; i--) {
            Map<String, Object> action = actions.get(i);
            if ("food".equals(action.get("type"))) return action;
        }
        return null;
    }

    private static Map<String, Object> lastRepeatableAction(List<Map<String, Object>> actions) {
        for (int i = actions.size() - 1; i >= 0; i--) {
            Map<String, Object> action = actions.get(i);
            Object type = action.get("type");
            if ("food".equals(type) || "water".equals(type) || "workout".equals(type)
                    || "sleep".equals(type)) return action;
        }
        return null;
    }

    private static boolean isContextCommand(Map<String, Object> action) {
        return "undo_last_batch".equals(action.get("type")) || "replace_last_food".equals(action.get("type"));
    }

    private static boolean isYesterdayCopy(String normalized) {
        return normalized.matches("(?iu).*(?:same\\s+(?:as\\s+)?yesterday|kal\\s+er\\s+moto).*");
    }

    private static boolean isStopPhrase(String message) {
        return TextNormalizer.defaultInstance().normalize(message).matches("(?iu)ajke\\s+ar\\s+na");
    }

    private static boolean isUndoPhrase(String normalized) {
        return normalized.matches("(?iu)(?:undo|ulta\\s+koro|ager\\s+(?:ta|counter)\\s+delete\\s+koro|"
                + "delete\\s+(?:the\\s+)?last\\s+(?:one|item|batch))");
    }

    private static boolean matchesOneMore(String normalized) {
        return normalized.matches("(?iu)(?:ar\\s+1(?:\\s+counter)?|1\\s+more|another(?:\\s+one)?|same\\s+again)");
    }

    private static String plural(String unit, double amount) {
        if (amount == 1) return unit;
        return switch (unit.toLowerCase(Locale.ROOT)) {
            case "piece" -> "pieces";
            case "glass" -> "glasses";
            case "serving" -> "servings";
            default -> unit + "s";
        };
    }

    private static String singular(String unit) {
        if (unit.endsWith("glasses")) return "glass";
        if (unit.endsWith("pieces")) return "piece";
        if (unit.endsWith("s") && !unit.endsWith("ss")) return unit.substring(0, unit.length() - 1);
        return unit;
    }

    private static double number(Object value) {
        return value instanceof Number number ? number.doubleValue() : 0;
    }

    private static String withNotes(List<String> notes, String reply) {
        return notes.isEmpty() ? reply : String.join("\n", notes) + "\n" + reply;
    }

    private static double round1(double value) {
        return Math.round(value * 10) / 10.0;
    }

    private record FollowUp(String reply, List<Map<String, Object>> actions) { }

    private record PendingYesterdayCopy(Instant expiresAt, List<Map<String, Object>> actions) {
        private PendingYesterdayCopy {
            actions = List.copyOf(actions);
        }
    }

    private static String selectClarification(String answer, List<String> options) {
        String normalized = TextNormalizer.defaultInstance().normalize(answer);
        if (normalized.equals("1")) return options.get(0);
        if (normalized.equals("2") && options.size() > 1) return options.get(1);
        for (String option : options) {
            if (normalized.equals(TextNormalizer.defaultInstance().normalize(option))) return option;
        }
        return null;
    }

    private static String replaceToken(String message, String input, String selected) {
        String normalizedInput = TextNormalizer.defaultInstance().normalize(input);
        Pattern token = Pattern.compile("(?iu)(?<![\\p{L}\\p{N}])" + Pattern.quote(normalizedInput)
                + "(?![\\p{L}\\p{N}])");
        return token.matcher(message).replaceFirst(Matcher.quoteReplacement(selected));
    }

    private static boolean isConfirmation(String text, String canonical) {
        String normalized = TextNormalizer.defaultInstance().normalize(text);
        for (String alias : LexiconLoader.defaultInstance().aliases("intents.txt", canonical)) {
            if (TextNormalizer.defaultInstance().normalize(alias).equals(normalized)) return true;
        }
        return false;
    }

    private record PendingClarification(String originalMessage, String input, List<String> options) {
        private PendingClarification {
            options = List.copyOf(options);
        }

        private String prompt() {
            return "Did you mean " + options.get(0) + " or " + options.get(1)
                    + "? Reply with one name or its number.";
        }
    }

    private Map<String, Object> foodTeachingAction(FoodDatabase.TeachingChange change) {
        Map<String, Object> action = Json.map("type", "food_taught", "name", change.food().name(),
                "hadPrevious", change.previousCustomFood() != null);
        if (change.previousCustomFood() != null) action.put("previousFood", foodMap(change.previousCustomFood()));
        return action;
    }

    private static Map<String, Object> foodMap(FoodDatabase.Food food) {
        return Json.map("name", food.name(), "aliases", food.aliases(), "unit", food.unit(),
                "calories", food.calories(), "carbs", food.carbs(), "protein", food.protein(),
                "fat", food.fat(), "kcalPer100g", food.kcalPer100g(), "gramsPerUnit", food.gramsPerUnit());
    }

    private String answerQuestion(String username, String question) throws IOException {
        String q = question.toLowerCase(Locale.ROOT);
        String today = LocalDate.now(RamadanService.TIME_ZONE).toString();
        UserProfile profile = profiles.find(username).orElse(new UserProfile(username));
        DailyGoals.Goals calculated = DailyGoals.forProfile(profile, workouts.isRestDay(username),
                ramadan.isEnabledForMode(username, LocalDate.now(RamadanService.TIME_ZONE)));
        double caloriesGoal = goals.value(username, "calories", calculated.calories);
        double waterGoal = goals.value(username, "waterCups", calculated.waterCups);
        double sleepGoal = goals.value(username, "sleepHours", PersonalizedCalculations.SLEEP_GOAL_HOURS);
        double workoutGoal = goals.value(username, "workoutMinutes", 30);

        if (has(q, "calorie", "calories", "kcal")) {
            NutritionService.Totals total = nutrition.totals(username, today);
            if (has(q, "goal", "target")) return "Your current calorie goal is " + Math.round(caloriesGoal) + " kcal per day.";
            return "Today: " + total.calories + " / " + Math.round(caloriesGoal) + " kcal. "
                    + Math.max(0, Math.round(caloriesGoal) - total.calories) + " kcal remain.";
        }
        if (has(q, "water", "pani", "paani")) {
            int cups = nutrition.cups(username, today);
            return "Today: " + cups + " / " + format(waterGoal) + " cups. "
                    + Math.max(0, waterGoal - cups) + " cups remain.";
        }
        if (has(q, "sleep", "ghum")) {
            double slept = sleep.hoursOn(username, today);
            return "You logged " + format(slept) + " of " + format(sleepGoal)
                    + " hours of sleep today.";
        }
        if (has(q, "week", "progress", "summary", "report", "shoptaho")) {
            List<DailyProgress> days = progress.recentDays(username, 7);
            int logged = 0;
            double calories = 0;
            for (DailyProgress day : days) {
                if (day.getCalories() != null) {
                    logged++;
                    calories += day.getCalories();
                }
            }
            return logged == 0 ? "There is no food logged in the last 7 days yet."
                    : "In the last 7 days, you logged food on " + logged + " days and averaged "
                    + Math.round(calories / logged) + " kcal on logged days.";
        }
        if (has(q, "workout", "exercise", "gym", "train")) {
            if (has(q, "goal", "target")) {
                return "Your current workout goal is " + format(workoutGoal) + " minutes per day.";
            }
            if (has(q, "suggest", "recommend", "should", "ideas", "idea")) {
                StringBuilder reply = new StringBuilder("Today's workout ideas:\n");
                for (Suggestion suggestion : SuggestionEngine.workoutSuggestions(profile, workouts.todaysSplit(username), 3)) {
                    reply.append("• ").append(suggestion.getTitle()).append(" — ").append(suggestion.getDetail()).append("\n");
                }
                return reply.toString().trim();
            }
            List<WorkoutItem> planned = workouts.itemsFor(username, today);
            long completed = planned.stream().filter(WorkoutItem::isDone).count();
            return "Today you completed " + completed + " of " + planned.size()
                    + " planned exercises. Your workout goal is " + format(workoutGoal) + " minutes.";
        }
        if (has(q, "eat", "food", "meal", "kha")) {
            NutritionService.Totals total = nutrition.totals(username, today);
            StringBuilder reply = new StringBuilder("You have logged ").append(total.calories).append(" of ")
                    .append(Math.round(caloriesGoal)).append(" kcal today. Food ideas:\n");
            for (Suggestion suggestion : SuggestionEngine.foodSuggestions(profile, (int) Math.round(caloriesGoal),
                    3, desiFoods, SuggestionEngine.currentMealType())) {
                reply.append("• ").append(suggestion.getTitle()).append(" — ").append(suggestion.getDetail()).append("\n");
            }
            return reply.toString().trim();
        }
        return "I can answer questions about your food, water, workouts, sleep, goals and weekly summary. Type /help for examples.";
    }

    private static String helpText() {
        return "Try: “I ate 2 plates rice with chicken”, “I had 3 eggs and a banana”, "
                + "“200g chicken”, “dui plate bhat”, “drank 3 glasses of water”, "
                + "“did 10 pushups”, or “slept 7 hours”.\n"
                + "Set a goal with “set my calorie goal to 2500”. Ask “how many calories today?” for a summary.\n"
                + "Teach food with “biriyani 1 plate 450 kcal” or "
                + "“add food biriyani 1 plate 450 kcal protein 20 carbs 55 fat 18”.";
    }

    public void undoFoodTeaching(String username, Map<String, String> fields) throws IOException {
        String name = fields.getOrDefault("name", "").trim();
        if (name.isEmpty()) throw new IllegalArgumentException("Food name is required.");
        FoodDatabase.Food previous = null;
        if ("true".equals(fields.get("hadPrevious"))) {
            String aliases = fields.getOrDefault("previousAliases", "");
            previous = new FoodDatabase.Food(fields.get("previousName"),
                    aliases.isBlank() ? List.of(fields.get("previousName")) : List.of(aliases.split(";")),
                    fields.get("previousUnit"), Double.parseDouble(fields.get("previousCalories")),
                    Double.parseDouble(fields.get("previousCarbs")), Double.parseDouble(fields.get("previousProtein")),
                    Double.parseDouble(fields.get("previousFat")), Double.parseDouble(fields.get("previousKcalPer100g")),
                    Double.parseDouble(fields.get("previousGramsPerUnit")));
        }
        foodDatabase.restoreTeaching(username, name, previous);
    }

    private static boolean has(String text, String... words) {
        for (String word : words) if (text.contains(word)) return true;
        return false;
    }

    private static String format(double value) {
        return value == Math.rint(value) ? String.valueOf((long) value) : String.format(Locale.ROOT, "%.1f", value);
    }
}
