package com.healthsync.ai.service;

import com.healthsync.ai.model.Exercise;
import com.healthsync.ai.model.DesiFood;
import com.healthsync.ai.model.FoodItem;
import com.healthsync.ai.model.Suggestion;
import com.healthsync.ai.model.UserProfile;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Picks food and workout suggestions from built-in lists (no outside API), based on the user's goal,
 * daily calorie target, activity level and today's workout from the weekly split.
 */
public final class SuggestionEngine {
    private SuggestionEngine() {}

    // ---------------------------------------------------------
    // FOOD
    // ---------------------------------------------------------
    /**
     * Food suggestions, best first. A good serving is about a third of the day's calories:
     * muscle gain gets calorie-dense foods, weight loss gets filling foods that are high in protein per calorie.
     */
    public static List<Suggestion> foodSuggestions(UserProfile profile, int dailyKcal, int max,
                                                   DesiFoodCatalog desiFoods, String requestedMealType) {
        String goal = profile.getGoal() == null ? "" : profile.getGoal();
        int perMeal = Math.max(1, dailyKcal / 3);
        String mealType = NutritionService.MEAL_TYPES.contains(requestedMealType)
                ? requestedMealType : currentMealType();
        List<DesiFood> localDesiFoods = desiCandidates(desiFoods, goal, mealType, perMeal);

        Comparator<FoodItem> order;
        switch (goal) {
            case UserProfile.GOAL_GAIN_MUSCLE ->      // most calories and protein first
                    order = Comparator.comparingDouble((FoodItem f) -> f.getKcal() + 4 * f.getProteinG()).reversed();
            case UserProfile.GOAL_LOSE_WEIGHT ->      // most protein per calorie first
                    order = Comparator.comparingDouble((FoodItem f) -> f.getProteinG() / Math.max(1, f.getKcal())).reversed();
            case UserProfile.GOAL_IMPROVE_ENDURANCE ->   // most carbs first
                    order = Comparator.comparingDouble(FoodItem::getCarbsG).reversed();
            default ->                                // balanced: closest to half a meal
                    order = Comparator.comparingDouble((FoodItem f) -> Math.abs(f.getKcal() - perMeal / 2.0));
        }

        List<Suggestion> result = new ArrayList<>();
        Set<String> addedNames = new HashSet<>();
        for (DesiFood food : localDesiFoods) {
            if (result.size() >= max) break;
            addFoodSuggestion(result, addedNames, food.toFoodItem(), goal, dailyKcal);
        }

        List<FoodItem> foods = FoodCatalog.all();
        foods.sort(order);
        for (FoodItem f : foods) {
            if (result.size() >= max) break;
            // Losing weight: skip anything that would eat more than 60% of a meal's calories
            if (UserProfile.GOAL_LOSE_WEIGHT.equals(goal) && f.getKcal() > perMeal * 0.6) continue;
            addFoodSuggestion(result, addedNames, f, goal, dailyKcal);
        }
        return result;
    }

    private static List<DesiFood> desiCandidates(DesiFoodCatalog catalog, String goal, String mealType, int perMeal) {
        List<DesiFood> candidates = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        if (UserProfile.GOAL_LOSE_WEIGHT.equals(goal)) {
            for (String tag : List.of("lowcal", "highprotein", "veg")) {
                for (DesiFood food : catalog.byTag(tag)) addUnique(candidates, ids, food);
            }
        } else if (UserProfile.GOAL_GAIN_MUSCLE.equals(goal)) {
            for (DesiFood food : catalog.byTag("highprotein")) addUnique(candidates, ids, food);
        } else {
            candidates.addAll(catalog.all());
        }

        candidates.removeIf(food -> !food.hasTag(mealType)
                || (UserProfile.GOAL_LOSE_WEIGHT.equals(goal)
                && (food.getKcal() > perMeal * 0.6
                || !(food.hasTag("lowcal") || food.hasTag("highprotein") || food.hasTag("veg")))));

        Comparator<DesiFood> order;
        if (UserProfile.GOAL_GAIN_MUSCLE.equals(goal)) {
            order = Comparator.comparingDouble(DesiFood::getProtein).reversed();
        } else if (UserProfile.GOAL_LOSE_WEIGHT.equals(goal)) {
            order = Comparator.comparingDouble((DesiFood food) ->
                    food.getProtein() / Math.max(1, food.getKcal())).reversed();
        } else {
            order = Comparator.comparingDouble(food -> Math.abs(food.getKcal() - perMeal / 2.0));
        }
        candidates.sort(order);
        return candidates;
    }

    /** Ramadan meal ideas are filtered by the catalog's Sehri/Iftar tags and capped at two fried foods. */
    public static List<DesiFood> ramadanFoodSuggestions(DesiFoodCatalog catalog, String meal, String goal, int max) {
        List<DesiFood> candidates = new ArrayList<>(catalog.byTag(meal));
        if (UserProfile.GOAL_GAIN_MUSCLE.equals(goal)) {
            candidates.sort(Comparator.comparing((DesiFood food) -> !food.hasTag("highprotein"))
                    .thenComparing(Comparator.comparingDouble(DesiFood::getProtein).reversed()));
        } else if (UserProfile.GOAL_LOSE_WEIGHT.equals(goal)) {
            candidates.sort(Comparator.comparingInt(SuggestionEngine::weightLossFoodPriority)
                    .thenComparingDouble(DesiFood::getKcal));
        }

        List<DesiFood> result = new ArrayList<>();
        int friedItems = 0;
        for (DesiFood food : candidates) {
            boolean fried = isFriedFood(food);
            if (fried && friedItems >= 2) continue;
            result.add(food);
            if (fried) friedItems++;
            if (result.size() >= max) break;
        }
        return result;
    }

    /** Chooses a tagged meal for an explicit Ramadan question or the current enabled Ramadan phase. */
    public static String ramadanMealForQuestion(String question, boolean ramadanOn, RamadanService.Phase phase) {
        String text = question == null ? "" : question.toLowerCase(Locale.ROOT);
        if (containsAny(text, "sehri", "suhoor", "sahur", "সেহরি", "সাহরি")) return "sehri";
        if (containsAny(text, "iftar", "iftaar", "ইফতার")) return "iftar";

        boolean asksAboutRamadan = containsAny(text, "ramadan", "roza", "roja", "রমজান", "রোজা");
        if (!ramadanOn && !asksAboutRamadan) return null;
        if (asksAboutRamadan && !ramadanOn) return null;

        return phase == RamadanService.Phase.FASTING || phase == RamadanService.Phase.EVENING
                ? "iftar" : "sehri";
    }

    private static boolean containsAny(String text, String... words) {
        for (String word : words) if (text.contains(word)) return true;
        return false;
    }

    private static int weightLossFoodPriority(DesiFood food) {
        if (food.hasTag("lowcal")) return 0;
        if (food.hasTag("veg")) return 1;
        return 2;
    }

    private static boolean isFriedFood(DesiFood food) {
        if (food.hasTag("fried")) return true;
        String name = food.getName().toLowerCase(Locale.ROOT);
        return name.contains("fried") || name.contains("frit")
                || name.contains("bhaja") || name.contains("paratha")
                || name.contains("luchi") || name.contains("puri")
                || name.contains("samosa") || name.contains("singara")
                || name.contains("piyaju") || name.contains("beguni")
                || name.contains("chop") || name.contains("jilapi") || name.contains("jalebi");
    }

    private static void addUnique(List<DesiFood> foods, Set<String> ids, DesiFood food) {
        if (ids.add(food.getId())) foods.add(food);
    }

    private static void addFoodSuggestion(List<Suggestion> result, Set<String> names, FoodItem food,
                                          String goal, int dailyKcal) {
        String key = food.getName().toLowerCase(Locale.ROOT);
        if (!names.add(key)) return;
        int percent = (int) Math.round(food.getKcal() * 100.0 / Math.max(1, dailyKcal));
        String detail = String.format(Locale.US, "%s · %d kcal · %d g protein · %d g carbs",
                food.getServingLabel(), (int) food.getKcal(), (int) food.getProteinG(), (int) food.getCarbsG());
        result.add(new Suggestion(food.getName(), detail, foodReason(goal, percent, dailyKcal), food, null, null));
    }

    public static String currentMealType() {
        int hour = LocalTime.now().getHour();
        return hour < 11 ? "breakfast" : hour < 15 ? "lunch" : hour < 21 ? "dinner" : "snack";
    }

    private static String foodReason(String goal, int percent, int dailyKcal) {
        String share = String.format(Locale.US, "%d%% of your %,d kcal goal", percent, dailyKcal);
        return switch (goal) {
            case UserProfile.GOAL_GAIN_MUSCLE ->
                    "Calorie-dense with protein to help you reach " + String.format(Locale.US, "%,d", dailyKcal) + " kcal (" + share + ")";
            case UserProfile.GOAL_LOSE_WEIGHT -> "High protein for few calories, keeps you full (" + share + ")";
            case UserProfile.GOAL_IMPROVE_ENDURANCE -> "Carb-rich fuel for longer workouts (" + share + ")";
            default -> "Balanced choice for your goal (" + share + ")";
        };
    }

    // ---------------------------------------------------------
    // WORKOUTS
    // ---------------------------------------------------------
    /** goals: E = endurance, M = gain muscle, L = lose weight, H = overall health / maintain */
    private record Template(String name, String group, String setsReps, List<String> tags, String tip, String goals) {}

    private static Template t(String name, String group, String sets, String tags, String tip, String goals) {
        return new Template(name, group, sets, List.of(tags.split(",")), tip, goals);
    }

    private static final List<Template> WORKOUTS = List.of(
            // Cardio
            t("Running", "Cardio", "30 min easy pace", "Legs,Heart,Lungs", "Keep a pace where you can still talk in short sentences.", "ELH"),
            t("Interval Sprints", "Cardio", "8 x 30 s fast / 90 s walk", "Legs,Heart,Lungs", "Warm up for 5 minutes first; sprint hard, recover fully.", "EL"),
            t("Cycling", "Cardio", "40 min steady", "Quads,Calves,Heart", "Keep your knees in line with your feet and a steady cadence.", "ELH"),
            t("Jump Rope", "Cardio", "10 x 1 min / 30 s rest", "Calves,Shoulders,Heart", "Stay on the balls of your feet with small, quick jumps.", "EL"),
            t("Rowing Machine", "Cardio", "20 min steady", "Back,Legs,Heart", "Push with the legs first, then pull with the arms.", "ELH"),
            t("Brisk Walk", "Cardio", "30 min", "Legs,Heart,Core", "Swing your arms and walk fast enough to breathe harder.", "LH"),
            t("Swimming", "Cardio", "20 min easy laps", "Shoulders,Back,Heart", "Breathe every 2-3 strokes and keep a long, smooth stroke.", "EH"),
            // Strength
            t("Back Squats", "Legs", "4x8", "Quads,Glutes,Hamstrings", "Chest up, knees track over toes, go to at least parallel.", "M"),
            t("Deadlifts", "Back", "4x6", "Hamstrings,Glutes,Lower Back", "Keep the bar close and your back flat; push the floor away.", "M"),
            t("Bench Press", "Chest", "4x8", "Pectorals,Triceps,Front Deltoid", "Feet planted, shoulder blades pinched, lower to mid-chest.", "M"),
            t("Bent-Over Rows", "Back", "4x10", "Lats,Rhomboids,Biceps", "Hinge at the hips and pull the bar to your belly button.", "M"),
            t("Overhead Press", "Shoulders", "4x8", "Deltoids,Triceps,Core", "Squeeze your glutes and press straight up past your face.", "M"),
            t("Pull-Ups", "Back", "4x6", "Lats,Biceps,Rear Deltoid", "Start from a dead hang and pull your chest to the bar.", "M"),
            t("Bicep Curls", "Arms", "3x12", "Biceps,Forearms,Grip", "Keep elbows pinned to your sides; no swinging.", "M"),
            t("Walking Lunges", "Legs", "3x12 each leg", "Quads,Glutes,Balance", "Long steps, back knee nearly touches the floor.", "MLH"),
            t("Push-Ups", "Chest", "3x15", "Pectorals,Triceps,Core", "Body in a straight line; lower until your chest nearly touches.", "MLH"),
            // Full body / core
            t("Full-Body Circuit", "Full Body", "3 rounds: squats, push-ups, rows", "Full Body,Heart,Core", "Move between exercises with little rest to keep your heart rate up.", "LH"),
            t("Burpees", "Core", "4x10", "Full Body,Heart,Core", "Land softly and keep a steady rhythm.", "EL"),
            t("Plank", "Core", "3 x 45 s", "Abs,Core,Shoulders", "Squeeze glutes and abs; don't let your hips sag.", "MLHE"),
            t("Yoga Flow", "Core", "20 min", "Flexibility,Core,Balance", "Breathe slowly and move with your breath.", "H"));

    /**
     * Workout suggestions, best first. Exercises that match today's split come first (Legs day suggests leg
     * exercises). Sedentary and lightly active users get an easier version of the sets.
     * todaysSplit is e.g. "Legs", or null on a rest day / when no split is set.
     */
    public static List<Suggestion> workoutSuggestions(UserProfile profile, String todaysSplit, int max) {
        String letter = goalLetter(profile.getGoal());
        boolean easier = UserProfile.ACTIVITY_SEDENTARY.equals(profile.getActivityLevel())
                || UserProfile.ACTIVITY_LIGHTLY_ACTIVE.equals(profile.getActivityLevel());

        List<Template> matches = new ArrayList<>();
        for (Template w : WORKOUTS) if (w.goals().contains(letter)) matches.add(w);

        if (todaysSplit != null) {   // today's split group first, then the rest in list order (stable sort)
            matches.sort(Comparator.comparing((Template w) -> !todaysSplit.equalsIgnoreCase(w.group())));
        }

        List<Suggestion> result = new ArrayList<>();
        for (Template w : matches) {
            if (result.size() >= max) break;
            String sets = easier ? "Easier: " + easierSets(w.setsReps()) : w.setsReps();
            Exercise ex = new Exercise("suggest_" + w.name().toLowerCase(Locale.US).replaceAll("[^a-z0-9]+", "_"),
                    w.name(), w.group(), "", "", w.tip(), easier ? easierSets(w.setsReps()) : w.setsReps());
            result.add(new Suggestion(w.name(), w.group() + " · " + sets,
                    workoutReason(profile.getGoal(), w.group(), todaysSplit, easier), null, ex, w.tags()));
        }
        return result;
    }

    private static String workoutReason(String goal, String group, String today, boolean easier) {
        String why;
        if (UserProfile.GOAL_IMPROVE_ENDURANCE.equals(goal)) why = "Builds endurance";
        else if (UserProfile.GOAL_GAIN_MUSCLE.equals(goal)) why = "Builds muscle with heavier sets";
        else if (UserProfile.GOAL_LOSE_WEIGHT.equals(goal)) why = "Burns calories";
        else why = "Good for overall health";
        if (today != null && today.equalsIgnoreCase(group)) why += " · matches today's " + today + " day";
        if (easier) why += " · scaled for your activity level";
        return why;
    }

    // A gentler version of the sets for less active users: fewer sets, shorter time
    private static String easierSets(String sets) {
        // "20 min" is shortened before "40 min", so the 40 -> 20 change isn't shortened a second time
        return sets.replace("4x", "3x").replace("20 min", "10 min").replace("40 min", "20 min")
                .replace("30 min", "15 min").replace("10 x 1 min", "5 x 1 min")
                .replace("8 x 30 s", "5 x 30 s").replace("3 rounds", "2 rounds");
    }

    private static String goalLetter(String goal) {
        if (UserProfile.GOAL_IMPROVE_ENDURANCE.equals(goal)) return "E";
        if (UserProfile.GOAL_GAIN_MUSCLE.equals(goal)) return "M";
        if (UserProfile.GOAL_LOSE_WEIGHT.equals(goal)) return "L";
        return "H";   // maintain weight and improve overall health
    }
}
