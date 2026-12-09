package com.healthsync.ai.service;

import com.healthsync.ai.external.FreeExerciseDbClient;
import com.healthsync.ai.external.OpenFoodFactsClient;
import com.healthsync.ai.storage.TextFileStore;

/** Creates every service once and holds them, so the web handler can use them. */
public class ServiceHub {
    public final AuthService auth;
    public final ProfileService profiles;
    public final ProgressService progress;
    public final NutritionService nutrition;
    public final WorkoutService workouts;
    public final SleepService sleep;
    public final ChatService chat;
    public final GoalService goals;
    public final FoodDatabase foodDatabase;
    public final FoodParser foodParser;
    public final MessageParser messageParser;
    public final LexiconLoader lexicon;
    public final NaiveBayesIntentClassifier intentClassifier;
    public final RamadanService ramadan;
    public final RamadanWaterService ramadanWater;
    public final WeightLogService weights;
    public final WeeklyReportService weeklyReport;
    public final OverworkService overwork;
    public final CatchUpService catchups;
    public final ExerciseCatalog exercises = new ExerciseCatalog();
    public final OpenFoodFactsClient foodApi = new OpenFoodFactsClient();
    public final DesiFoodCatalog desiFoods;
    public final FoodSearchService foodSearch;

    public ServiceHub(TextFileStore store) {
        this(store, true);
    }

    /** Tests can skip the unrelated exercise-catalog network load. */
    public ServiceHub(TextFileStore store, boolean loadExerciseCatalog) {
        lexicon = LexiconLoader.defaultInstance();
        intentClassifier = NaiveBayesIntentClassifier.defaultInstance();
        auth = new AuthService(store);
        profiles = new ProfileService(store);
        progress = new ProgressService(store);
        nutrition = new NutritionService(store, progress);
        workouts = new WorkoutService(store);
        sleep = new SleepService(store, progress);
        ramadan = new RamadanService(store);
        ramadanWater = new RamadanWaterService(store, nutrition);
        weights = new WeightLogService(store, profiles);
        weeklyReport = new WeeklyReportService(weights, profiles, progress, nutrition, workouts, ramadan);
        overwork = new OverworkService(profiles, progress, workouts);
        catchups = new CatchUpService(store, profiles, workouts, nutrition, overwork);
        desiFoods = new DesiFoodCatalog();
        foodSearch = new FoodSearchService(desiFoods, foodApi);
        goals = new GoalService(store);
        foodDatabase = new FoodDatabase(store);
        foodParser = new FoodParser(foodDatabase);
        messageParser = new MessageParser(foodParser, lexicon, intentClassifier);
        chat = new ChatService(store, profiles, nutrition, workouts, sleep, progress, desiFoods, ramadan,
                foodDatabase, messageParser, goals);
        if (loadExerciseCatalog) new FreeExerciseDbClient().loadInBackground(exercises);
    }
}
