package com.healthsync.ai.web;

import com.healthsync.ai.model.*;
import com.healthsync.ai.service.*;
import com.healthsync.ai.service.AuthService.AuthException;
import com.healthsync.ai.util.Json;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.*;

/** Receives every /api/... request and sends it to the right service. All data is private to the logged-in user. */
public class ApiHandler implements HttpHandler {
    private static final String COOKIE = "session";

    private final ServiceHub s;

    /** Thrown when a page that needs a login is opened without one. */
    private static class NotLoggedIn extends Exception { }

    public ApiHandler(ServiceHub services) {
        this.s = services;
    }

    @Override
    public void handle(HttpExchange ex) throws IOException {
        String route = ex.getRequestMethod() + " " + ex.getRequestURI().getPath();
        try {
            switch (route) {
                // ----- account -----
                case "POST /api/signup" -> signup(ex);
                case "POST /api/login" -> login(ex);
                case "POST /api/logout" -> logout(ex);
                case "GET /api/me" -> me(ex);
                // ----- profile and dashboard -----
                case "GET /api/profile" -> getProfile(ex);
                case "POST /api/profile" -> saveProfile(ex);
                case "GET /api/dashboard" -> dashboard(ex);
                case "GET /api/ramadan" -> getRamadan(ex);
                case "POST /api/ramadan" -> saveRamadan(ex);
                // ----- nutrition and water -----
                case "GET /api/nutrition" -> nutrition(ex);
                case "GET /api/ramadan/water" -> ramadanWater(ex);
                case "POST /api/ramadan/water" -> addRamadanWater(ex);
                case "GET /api/ramadan/suggestions" -> ramadanSuggestions(ex);
                case "GET /api/foods/search" -> searchFoods(ex);
                case "POST /api/meals/add" -> addMeal(ex);
                case "POST /api/meals/servings" -> mealServings(ex);
                case "POST /api/meals/delete" -> deleteMeal(ex);
                case "POST /api/water/add" -> changeWater(ex, 1);
                case "POST /api/water/remove" -> changeWater(ex, -1);
                // ----- workouts -----
                case "GET /api/catchups" -> catchups(ex);
                case "GET /api/workouts" -> workouts(ex);
                case "GET /api/exercises/search" -> searchExercises(ex);
                case "POST /api/workouts/add" -> addWorkout(ex);
                case "POST /api/workouts/done" -> workoutDone(ex);
                case "POST /api/workouts/delete" -> deleteWorkout(ex);
                case "POST /api/split" -> saveSplit(ex);
                // ----- sleep -----
                case "GET /api/sleep" -> sleep(ex);
                case "POST /api/sleep/log" -> logSleep(ex);
                case "POST /api/sleep/delete" -> deleteSleep(ex);
                case "POST /api/sleep/schedule" -> saveSchedule(ex);
                case "POST /api/sleep/schedule/delete" -> deleteSchedule(ex);
                case "POST /api/sleep/ramadan-alarm" -> setRamadanSehriAlarm(ex);
                // ----- progress and suggestions -----
                case "GET /api/progress" -> progress(ex);
                case "GET /api/streak" -> streak(ex);
                case "GET /api/weight" -> weightHistory(ex);
                case "POST /api/weight" -> logWeight(ex);
                case "GET /api/report" -> weeklyReport(ex);
                case "GET /api/suggestions" -> suggestions(ex);
                // ----- AI coach chat -----
                case "GET /api/chat" -> chatHistory(ex);
                case "POST /api/chat" -> chatSend(ex);
                case "POST /api/chat/clear" -> chatClear(ex);
                case "POST /api/chat/food/undo" -> undoFoodTeaching(ex);
                case "POST /api/goals/update" -> updateGoal(ex);
                default -> Http.sendError(ex, 404, "Unknown API route.");
            }
        } catch (NotLoggedIn e) {
            Http.sendError(ex, 401, "Not logged in.");
        } catch (AuthException e) {
            Http.sendError(ex, 400, e.getMessage());
        } catch (NumberFormatException e) {
            Http.sendError(ex, 400, "Please enter valid numbers.");
        } catch (java.time.format.DateTimeParseException e) {
            Http.sendError(ex, 400, "Please enter a valid date or time.");
        } catch (IllegalArgumentException e) {          // validation errors from the model classes
            Http.sendError(ex, 400, e.getMessage());
        } catch (Exception e) {
            e.printStackTrace();
            Http.sendError(ex, 500, "Server error. Please try again.");
        }
    }

    // =====================================================================
    // ACCOUNT
    // =====================================================================
    private void signup(HttpExchange ex) throws Exception {
        Map<String, String> form = Http.parseForm(Http.readBody(ex));
        s.auth.register(form.get("username"), form.get("password"));
        startSession(ex, form.get("username"), form.get("password"));
    }

    private void login(HttpExchange ex) throws Exception {
        Map<String, String> form = Http.parseForm(Http.readBody(ex));
        startSession(ex, form.get("username"), form.get("password"));
    }

    private void startSession(HttpExchange ex, String username, String password) throws Exception {
        String token = s.auth.login(username, password);
        ex.getResponseHeaders().add("Set-Cookie", COOKIE + "=" + token + "; Path=/; HttpOnly; SameSite=Lax; Max-Age="
                + AuthService.SESSION_LIFETIME.toSeconds() + (Http.isHttps(ex) ? "; Secure" : ""));
        String name = username.trim().toLowerCase();
        Http.sendObject(ex, 200, Json.map("ok", true, "username", name,
                "profileComplete", s.profiles.find(name).isPresent()));
    }

    private void logout(HttpExchange ex) throws IOException {
        s.auth.logout(Http.getCookie(ex, COOKIE));
        ex.getResponseHeaders().add("Set-Cookie", COOKIE + "=; Path=/; HttpOnly; SameSite=Lax; Max-Age=0"
                + (Http.isHttps(ex) ? "; Secure" : ""));
        Http.sendJson(ex, 200, Http.json("ok", true));
    }

    private void me(HttpExchange ex) throws IOException {
        String username = s.auth.getUsername(Http.getCookie(ex, COOKIE));
        if (username == null) Http.sendError(ex, 401, "Not logged in.");
        else Http.sendObject(ex, 200, Json.map("username", username, "profileComplete", s.profiles.find(username).isPresent()));
    }

    /** Returns the logged-in username or throws NotLoggedIn (answered with 401). */
    private String user(HttpExchange ex) throws NotLoggedIn {
        String username = s.auth.getUsername(Http.getCookie(ex, COOKIE));
        if (username == null) throw new NotLoggedIn();
        return username;
    }

    private static String today() { return LocalDate.now(RamadanService.TIME_ZONE).toString(); }

    private boolean isRamadanActive(String username) throws IOException {
        return s.ramadan.isActive(username, LocalDate.now(RamadanService.TIME_ZONE));
    }

    private boolean isRamadanMode(String username) throws IOException {
        return s.ramadan.isEnabledForMode(username, LocalDate.now(RamadanService.TIME_ZONE));
    }

    private static String formatGoal(double value) {
        return value == Math.rint(value) ? String.valueOf((long) value) : String.format(Locale.ROOT, "%.1f", value);
    }

    private static Map<String, String> form(HttpExchange ex) throws IOException { return Http.parseForm(Http.readBody(ex)); }

    private static Map<String, String> query(HttpExchange ex) { return Http.parseForm(ex.getRequestURI().getRawQuery()); }

    private static String need(Map<String, String> f, String key) {
        String v = f.get(key);
        if (v == null || v.isBlank()) throw new IllegalArgumentException("Missing value: " + key);
        return v.trim();
    }

    private static double num(Map<String, String> f, String key) { return Double.parseDouble(need(f, key)); }

    private static double numOr(Map<String, String> f, String key, double fallback) {
        String v = f.get(key);
        return v == null || v.isBlank() ? fallback : Double.parseDouble(v.trim());
    }

    private static boolean flag(Map<String, String> f, String key) {
        String v = f.get(key);
        return "true".equals(v) || "on".equals(v) || "1".equals(v);
    }

    // =====================================================================
    // PROFILE and DASHBOARD
    // =====================================================================
    private Map<String, Object> goalsMap(String username, UserProfile profile) throws IOException {
        boolean ramadanActive = isRamadanActive(username);
        DailyGoals.Goals g = DailyGoals.forProfile(profile, s.workouts.isRestDay(username), isRamadanMode(username));
        int calories = (int) Math.round(s.goals.value(username, "calories", g.calories));
        double waterCups = s.goals.value(username, "waterCups", g.waterCups);
        if (ramadanActive) waterCups = Math.max(1, Math.round(waterCups));
        else waterCups = Math.max(0.5, Math.round(waterCups * 2) / 2.0); // 10.4 cups -> 10.5 cups, easier to read
        double waterLitres = waterCups / 4.0;
        double sleepHours = s.goals.value(username, "sleepHours", PersonalizedCalculations.SLEEP_GOAL_HOURS);
        double workoutMinutes = s.goals.value(username, "workoutMinutes", 30);
        Map<String, Object> m = Json.map("calories", calories, "waterCups", waterCups, "waterLitres", waterLitres,
                "sleepHours", sleepHours, "workoutMinutes", workoutMinutes);
        m.put("sleepSuggestion", s.goals.override(username, "sleepHours").isPresent()
                ? formatGoal(sleepHours) + " hours"
                : profile == null ? "7 to 9 hours" : PersonalizedCalculations.getSleepSuggestion(profile.getAge()));
        m.put("usingDefaults", profile == null);
        return m;
    }

    private static Map<String, Object> profileMap(UserProfile p) {
        return Json.map("name", p.getName(), "age", p.getAge(), "gender", p.getGender(), "heightCm", p.getHeightCm(),
                "weightKg", p.getWeightKg(), "activityLevel", p.getActivityLevel(), "goal", p.getGoal(),
                "pregnant", p.isPregnant(), "breastfeeding", p.isBreastfeeding());
    }

    private void getProfile(HttpExchange ex) throws Exception {
        String u = user(ex);
        UserProfile p = s.profiles.find(u).orElse(null);
        Map<String, Object> out = Json.map("username", u, "complete", p != null,
                "profile", profileMap(p != null ? p : new UserProfile(u)),
                "goals", goalsMap(u, p),
                "genders", UserProfile.GENDERS, "activityLevels", UserProfile.ACTIVITY_LEVELS, "goalOptions", UserProfile.GOALS);
        Http.sendObject(ex, 200, out);
    }

    private void saveProfile(HttpExchange ex) throws Exception {
        String u = user(ex);
        Map<String, String> f = form(ex);
        UserProfile p = new UserProfile(u, f.getOrDefault("name", ""), (int) Math.round(num(f, "age")), need(f, "gender"),
                num(f, "heightCm"), num(f, "weightKg"), need(f, "activityLevel"), need(f, "goal"),
                flag(f, "pregnant"), flag(f, "breastfeeding"));
        s.profiles.save(p);
        Http.sendObject(ex, 200, Json.map("ok", true, "goals", goalsMap(u, p)));
    }

    private void dashboard(HttpExchange ex) throws Exception {
        String u = user(ex);
        String date = today();
        UserProfile p = s.profiles.find(u).orElse(null);
        Map<String, Object> goals = goalsMap(u, p);
        NutritionService.Totals totals = s.nutrition.totals(u, date);
        List<WorkoutItem> plan = s.workouts.itemsFor(u, date);
        long done = plan.stream().filter(WorkoutItem::isDone).count();
        String split = s.workouts.getSplit(u).get(WorkoutService.todayIndex());
        double slept = s.sleep.hoursOn(u, date);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("username", u);
        out.put("name", p != null && !p.getName().isBlank() ? p.getName() : u);
        out.put("profileComplete", p != null);
        out.put("ramadanActive", isRamadanActive(u));
        out.put("goals", goals);
        out.put("calories", Json.map("eaten", totals.calories, "goal", goals.get("calories")));
        out.put("water", Json.map("cups", s.nutrition.cups(u, date), "goalCups", goals.get("waterCups")));
        out.put("workout", Json.map("done", done, "total", plan.size(), "todaysSplit", split));
        out.put("sleep", Json.map("hours", Math.round(slept * 10) / 10.0, "goal", goals.get("sleepHours")));
        Http.sendObject(ex, 200, out);
    }

    private void getRamadan(HttpExchange ex) throws Exception {
        String u = user(ex);
        RamadanSettings settings = s.ramadan.get(u);
        UserProfile profile = s.profiles.find(u).orElse(null);
        Http.sendObject(ex, 200, ramadanMap(settings, profile));
    }

    private void saveRamadan(HttpExchange ex) throws Exception {
        String u = user(ex);
        Map<String, String> f = form(ex);
        boolean enabled = flag(f, "enabled");
        boolean confirmedSafety = flag(f, "confirmedSafety");
        UserProfile profile = s.profiles.find(u).orElse(null);
        boolean profileNeedsSafety = profile != null && (profile.isPregnant() || profile.isBreastfeeding());
        if ((enabled || profileNeedsSafety) && !confirmedSafety) {
            throw new IllegalArgumentException("Please confirm the Ramadan safety information.");
        }

        String startValue = f.getOrDefault("startDate", "").trim();
        String sehriValue = f.getOrDefault("sehriTime", "").trim();
        String iftarValue = f.getOrDefault("iftarTime", "").trim();
        LocalDate startDate = startValue.isEmpty() ? null : LocalDate.parse(startValue);
        LocalTime sehriTime = sehriValue.isEmpty() ? null : LocalTime.parse(sehriValue);
        LocalTime iftarTime = iftarValue.isEmpty() ? null : LocalTime.parse(iftarValue);
        RamadanSettings settings = new RamadanSettings(u, enabled, startDate, sehriTime, iftarTime, confirmedSafety);
        s.ramadan.save(settings);

        Map<String, Object> out = ramadanMap(settings, profile);
        out.put("ok", true);
        Http.sendObject(ex, 200, out);
    }

    private Map<String, Object> ramadanMap(RamadanSettings settings, UserProfile profile) {
        ZonedDateTime nowDhaka = ZonedDateTime.now(RamadanService.TIME_ZONE);
        RamadanService.DayStatus day = s.ramadan.dayNumber(settings, nowDhaka.toLocalDate());
        RamadanService.PhaseState state = s.ramadan.state(settings, nowDhaka);
        List<String> warnings = new ArrayList<>();
        if (profile != null && profile.isPregnant()) {
            warnings.add("Your profile indicates pregnancy. Please consult a doctor about fasting.");
        }
        if (profile != null && profile.isBreastfeeding()) {
            warnings.add("Your profile indicates breastfeeding. Please consult a doctor about fasting.");
        }
        Map<String, Object> saved = Json.map(
                "username", settings.getUsername(),
                "enabled", settings.isEnabled(),
                "startDate", settings.getStartDate() == null ? "" : settings.getStartDate().toString(),
                "sehriTime", settings.getSehriTime() == null ? "" : settings.getSehriTime().toString(),
                "iftarTime", settings.getIftarTime() == null ? "" : settings.getIftarTime().toString(),
                "confirmedSafety", settings.isConfirmedSafety());
        return Json.map(
                "settings", saved,
                "enabled", settings.isEnabled(),
                "dayNumber", day.ended() ? "ended" : day.dayNumber(),
                "daysUntilStart", day.daysUntilStart(),
                "ended", day.ended(),
                "state", state.phase().name(),
                "secondsToNext", state.secondsToNext(),
                "countdownLabel", state.label(),
                "fastingHours", s.ramadan.fastingHours(settings),
                "warnings", warnings);
    }

    private void ramadanWater(HttpExchange ex) throws Exception {
        String u = user(ex);
        Http.sendObject(ex, 200, ramadanWaterMap(u, today()));
    }

    private void addRamadanWater(HttpExchange ex) throws Exception {
        String u = user(ex);
        if (!isRamadanActive(u)) {
            throw new IllegalArgumentException("Ramadan water slots are not active today.");
        }
        String slot = need(form(ex), "slot");
        s.ramadanWater.addCup(u, today(), slot);
        Map<String, Object> out = ramadanWaterMap(u, today());
        out.put("ok", true);
        Http.sendObject(ex, 200, out);
    }

    private Map<String, Object> ramadanWaterMap(String username, String date) throws IOException {
        UserProfile profile = s.profiles.find(username).orElse(null);
        Map<String, Object> goals = goalsMap(username, profile);
        Map<String, Integer> targets = RamadanWaterService.slotTargets((Double) goals.get("waterCups"));
        RamadanWaterLog log = s.ramadanWater.get(username, date);
        String[] slotNames = {"iftar", "taraweeh", "beforeSleep", "sehri"};
        String[] labels = {"Iftar", "Taraweeh", "Before sleep", "Sehri"};
        List<Map<String, Object>> slots = new ArrayList<>();
        for (int i = 0; i < slotNames.length; i++) {
            slots.add(Json.map("slot", slotNames[i], "label", labels[i], "target", targets.get(slotNames[i]),
                    "done", log.cupsFor(slotNames[i])));
        }
        int goalCups = targets.values().stream().mapToInt(Integer::intValue).sum();
        return Json.map("active", isRamadanActive(username),
                "date", date, "goalCups", goalCups, "slots", slots, "doneCups", log.getTotal(),
                "total", log.getTotal(), "hydrationCups", s.nutrition.cups(username, date));
    }

    // =====================================================================
    // NUTRITION and WATER
    // =====================================================================
    private static Map<String, Object> mealMap(LoggedMeal m) {
        Map<String, Object> o = Json.map("id", m.getId(), "mealType", m.getMealType(), "name", m.getFoodName(),
                "servings", m.getServings(), "servingLabel", m.getServingLabel(), "imageUrl", m.getImageUrl());
        o.put("kcalPerServing", m.getCaloriesPerServing());
        o.put("totalKcal", Math.round(m.getTotalCalories()));
        o.put("totalCarbs", Math.round(m.getTotalCarbs() * 10) / 10.0);
        o.put("totalProtein", Math.round(m.getTotalProtein() * 10) / 10.0);
        o.put("totalFat", Math.round(m.getTotalFat() * 10) / 10.0);
        return o;
    }

    private static Map<String, Object> foodMap(FoodItem f) {
        return Json.map("code", f.getCode(), "name", f.getName(), "brand", f.getBrand(), "imageUrl", f.getImageUrl(),
                "servingLabel", f.getServingLabel(), "kcal", Math.round(f.getKcal()), "carbs", Math.round(f.getCarbsG() * 10) / 10.0,
                "protein", Math.round(f.getProteinG() * 10) / 10.0, "fat", Math.round(f.getFatG() * 10) / 10.0,
                "source", f.getSource(), "banglaName", f.getBanglaName());
    }

    private void nutrition(HttpExchange ex) throws Exception {
        String u = user(ex);
        String date = today();
        UserProfile p = s.profiles.find(u).orElse(null);
        Map<String, Object> goals = goalsMap(u, p);
        boolean ramadanMode = isRamadanMode(u);
        boolean ramadanActive = isRamadanActive(u);
        List<Map<String, Object>> meals = new ArrayList<>();
        List<LoggedMeal> dayMeals = s.nutrition.mealsFor(u, date);
        double sehriCalories = 0;
        double iftarCalories = 0;
        for (LoggedMeal m : dayMeals) {
            meals.add(mealMap(m));
            if (ramadanMode) {
                String type = m.getMealType();
                if ("sehri".equals(type) || "breakfast".equals(type)) sehriCalories += m.getTotalCalories();
                else if ("iftar".equals(type) || "snack".equals(type) || "lunch".equals(type) || "dinner".equals(type)) {
                    iftarCalories += m.getTotalCalories();
                }
            }
        }
        NutritionService.Totals t = s.nutrition.totals(u, date);
        int goal = (Integer) goals.get("calories");
        int cups = s.nutrition.cups(u, date);
        double goalCups = (Double) goals.get("waterCups");

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("date", date);
        out.put("goals", goals);
        out.put("meals", meals);
        out.put("mealTypes", ramadanMode ? NutritionService.RAMADAN_MEAL_TYPES : NutritionService.MEAL_TYPES);
        out.put("ramadanMode", ramadanMode);
        out.put("ramadanActive", ramadanActive);
        out.put("totals", Json.map("calories", t.calories, "carbs", t.carbs, "protein", t.protein, "fat", t.fat,
                "caloriesLeft", Math.max(goal - t.calories, 0),
                "percent", goal == 0 ? 0 : Math.min(t.calories * 100 / goal, 100)));
        if (ramadanMode) {
            double halfGoal = goal / 2.0;
            out.put("calorieSplit", Json.map(
                    "sehri", Json.map("eaten", Math.round(sehriCalories), "goal", halfGoal,
                            "percent", halfGoal <= 0 ? 0 : Math.min(100, Math.round(sehriCalories * 100 / halfGoal))),
                    "iftar", Json.map("eaten", Math.round(iftarCalories), "goal", halfGoal,
                            "percent", halfGoal <= 0 ? 0 : Math.min(100, Math.round(iftarCalories * 100 / halfGoal)))));
            out.put("ramadanWeightLossNote", p != null && UserProfile.GOAL_LOSE_WEIGHT.equals(p.getGoal()));
        } else {
            out.put("calorieSplit", null);
            out.put("ramadanWeightLossNote", false);
        }
        out.put("water", Json.map("cups", cups, "goalCups", goalCups,
                "cupsRemaining", Math.max(goalCups - cups, 0),
                "percent", goalCups <= 0 ? 0 : (int) Math.min(cups * 100.0 / goalCups, 100)));
        Http.sendObject(ex, 200, out);
    }

    /** Searches the local Bangladeshi and built-in catalogs before Open Food Facts. */
    private void searchFoods(HttpExchange ex) throws Exception {
        user(ex);
        String q = query(ex).getOrDefault("q", "").trim();
        if (q.isEmpty()) { Http.sendObject(ex, 200, Json.map("foods", List.of(), "source", "none")); return; }
        FoodSearchService.SearchResults results = s.foodSearch.search(q);
        List<Map<String, Object>> foods = new ArrayList<>();
        for (FoodItem food : results.foods()) foods.add(foodMap(food));
        Map<String, Object> response = Json.map("foods", foods, "source", results.source());
        if (!results.notice().isBlank()) response.put("notice", results.notice());
        Http.sendObject(ex, 200, response);
    }

    private void addMeal(HttpExchange ex) throws Exception {
        String u = user(ex);
        Map<String, String> f = form(ex);
        String type = f.getOrDefault("mealType", "snack").toLowerCase(Locale.ROOT);
        boolean ramadanMode = isRamadanMode(u);
        List<String> allowedTypes = ramadanMode
                ? NutritionService.RAMADAN_MEAL_TYPES : NutritionService.MEAL_TYPES;
        if (!allowedTypes.contains(type)) {
            throw new IllegalArgumentException(ramadanMode
                    ? "Choose Sehri, Iftar or Snack during Ramadan."
                    : "Choose breakfast, lunch, dinner or snack.");
        }
        LoggedMeal m = new LoggedMeal(java.util.UUID.randomUUID().toString().substring(0, 8), u, today(), type,
                need(f, "name"), numOr(f, "servings", 1), num(f, "kcal"), numOr(f, "protein", 0),
                numOr(f, "carbs", 0), numOr(f, "fat", 0), f.getOrDefault("servingLabel", ""), f.getOrDefault("imageUrl", ""));
        s.nutrition.addMeal(m);
        Http.sendObject(ex, 200, Json.map("ok", true, "meal", mealMap(m)));
    }

    private void mealServings(HttpExchange ex) throws Exception {
        String u = user(ex);
        Map<String, String> f = form(ex);
        s.nutrition.setServings(u, need(f, "id"), num(f, "servings"));
        Http.sendJson(ex, 200, Http.json("ok", true));
    }

    private void deleteMeal(HttpExchange ex) throws Exception {
        String u = user(ex);
        s.nutrition.deleteMeal(u, need(form(ex), "id"));
        Http.sendJson(ex, 200, Http.json("ok", true));
    }

    private void changeWater(HttpExchange ex, int delta) throws Exception {
        String u = user(ex);
        int cups = s.nutrition.changeCups(u, today(), delta);
        Http.sendObject(ex, 200, Json.map("ok", true, "cups", cups));
    }

    // =====================================================================
    // WORKOUTS
    // =====================================================================
    private static Map<String, Object> exerciseMap(Exercise e) {
        return Json.map("id", e.getId(), "name", e.getName(), "group", e.getMuscleGroup(), "equipment", e.getEquipment(),
                "level", e.getLevel(), "tips", e.getInstructions(), "setsReps", e.getDefaultSetsReps());
    }

    private static Map<String, Object> itemMap(WorkoutItem w) {
        return Json.map("id", w.getId(), "name", w.getName(), "group", w.getGroup(), "setsReps", w.getSetsReps(),
                "tips", w.getTips(), "done", w.isDone());
    }

    private void workouts(HttpExchange ex) throws Exception {
        String u = user(ex);
        boolean ramadanMode = isRamadanMode(u);
        WeeklySplit split = s.workouts.getSplit(u);
        String todaySplit = split.get(WorkoutService.todayIndex());
        boolean reduceSets = ramadanMode && WorkoutService.isRamadanStrengthDay(todaySplit);
        List<Map<String, Object>> items = new ArrayList<>();
        for (WorkoutItem w : s.workouts.itemsFor(u, today())) {
            Map<String, Object> item = itemMap(w);
            if (reduceSets) item.put("setsReps", WorkoutService.reduceSetsForRamadan(w.getSetsReps()));
            items.add(item);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("items", items);
        out.put("split", Arrays.asList(split.getDays()));
        out.put("dayNames", WeeklySplit.DAY_NAMES);
        out.put("splitOptions", WeeklySplit.OPTIONS);
        out.put("todayIndex", WorkoutService.todayIndex());
        out.put("filters", ExerciseCatalog.FILTERS);
        out.put("ramadanMode", ramadanMode);
        out.put("intensity", ramadanMode ? "Moderate" : "");
        out.put("ramadanTip", ramadanMode ? WorkoutService.RAMADAN_TIP : "");
        Http.sendObject(ex, 200, out);
    }

    private void searchExercises(HttpExchange ex) throws Exception {
        user(ex);
        Map<String, String> q = query(ex);
        List<Map<String, Object>> list = new ArrayList<>();
        for (Exercise e : s.exercises.search(q.get("q"), q.get("group"))) list.add(exerciseMap(e));
        Http.sendObject(ex, 200, Json.map("exercises", list, "fromApi", s.exercises.isFromApi()));
    }

    private void addWorkout(HttpExchange ex) throws Exception {
        String u = user(ex);
        Map<String, String> f = form(ex);
        WorkoutItem item = new WorkoutItem(u, today(), need(f, "name"), f.getOrDefault("group", ""),
                f.getOrDefault("setsReps", "3x10"), f.getOrDefault("tips", ""));
        s.workouts.add(item);
        Http.sendObject(ex, 200, Json.map("ok", true, "item", itemMap(item)));
    }

    private void workoutDone(HttpExchange ex) throws Exception {
        String u = user(ex);
        Map<String, String> f = form(ex);
        String id = need(f, "id");
        boolean done = flag(f, "done");
        if (!s.catchups.setWorkoutDone(u, id, done)) s.workouts.setDone(u, id, done);
        Http.sendJson(ex, 200, Http.json("ok", true));
    }

    private void catchups(HttpExchange ex) throws Exception {
        String u = user(ex);
        UserProfile profile = s.profiles.find(u).orElse(null);
        Map<String, Object> goals = goalsMap(u, profile);
        double waterGoalCups = ((Number) goals.get("waterCups")).doubleValue();
        Http.sendObject(ex, 200, s.catchups.get(u, waterGoalCups));
    }

    private void deleteWorkout(HttpExchange ex) throws Exception {
        String u = user(ex);
        s.workouts.delete(u, need(form(ex), "id"));
        Http.sendJson(ex, 200, Http.json("ok", true));
    }

    private void saveSplit(HttpExchange ex) throws Exception {
        String u = user(ex);
        Map<String, String> f = form(ex);
        String[] days = new String[7];
        for (int i = 0; i < 7; i++) days[i] = need(f, "day" + i);
        s.workouts.saveSplit(new WeeklySplit(u, days));
        Http.sendObject(ex, 200, Json.map("ok", true, "split", Arrays.asList(days)));
    }

    // =====================================================================
    // SLEEP
    // =====================================================================
    private static Map<String, Object> scheduleMap(SleepSchedule sc) {
        boolean sehriAlarm = SleepService.isRamadanSehriAlarm(sc.getId(), sc.getUsername());
        return Json.map("id", sc.getId(), "label", sehriAlarm ? "Sehri alarm" : sc.label(),
                "ramadanSehriAlarm", sehriAlarm, "days", new ArrayList<>(sc.getDays()),
                "bedMinutes", sc.getBedMinutes(), "wakeMinutes", sc.getWakeMinutes(),
                "bedAlarm", sc.isBedAlarm(), "wakeAlarm", sc.isWakeAlarm());
    }

    private void sleep(HttpExchange ex) throws Exception {
        String u = user(ex);
        UserProfile p = s.profiles.find(u).orElse(null);
        Map<String, Object> goals = goalsMap(u, p);
        List<Map<String, Object>> logs = new ArrayList<>();
        for (SleepEntry e : s.sleep.recent(u, 14)) {
            logs.add(Json.map("id", e.getId(), "date", e.getDate(), "bedTime", e.getBedTime(), "wakeTime", e.getWakeTime(),
                    "quality", e.getQuality(), "hours", Math.round(e.getDurationHours() * 100) / 100.0));
        }
        List<Map<String, Object>> schedules = new ArrayList<>();
        for (SleepSchedule sc : s.sleep.schedules(u)) schedules.add(scheduleMap(sc));
        double slept = s.sleep.hoursOn(u, today());

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("today", today());
        out.put("goalHours", goals.get("sleepHours"));
        out.put("suggestion", goals.get("sleepSuggestion"));
        out.put("sleptToday", Math.round(slept * 100) / 100.0);
        out.put("logs", logs);
        out.put("schedules", schedules);
        out.put("weekCodes", SleepSchedule.WEEK_CODES);
        out.put("weekNames", SleepSchedule.WEEK_NAMES);
        RamadanSettings ramadanSettings = s.ramadan.get(u);
        out.put("ramadanMode", isRamadanMode(u));
        out.put("ramadanEnabled", ramadanSettings.isEnabled());
        out.put("ramadanActive", isRamadanActive(u));
        out.put("ramadanStartDate", ramadanSettings.getStartDate() == null ? "" : ramadanSettings.getStartDate().toString());
        Http.sendObject(ex, 200, out);
    }

    private void setRamadanSehriAlarm(HttpExchange ex) throws Exception {
        String u = user(ex);
        if (!isRamadanMode(u)) {
            throw new IllegalArgumentException("Enable Ramadan mode before setting a Sehri alarm.");
        }
        RamadanSettings settings = s.ramadan.get(u);
        if (settings.getSehriTime() == null) {
            throw new IllegalArgumentException("Set your Sehri time in Profile first.");
        }
        int alarmMinutes = SleepService.sehriAlarmMinute(settings.getSehriTime());
        SleepSchedule schedule = s.sleep.setRamadanSehriAlarm(u, alarmMinutes);
        Http.sendObject(ex, 200, Json.map("ok", true, "schedule", scheduleMap(schedule)));
    }

    private void logSleep(HttpExchange ex) throws Exception {
        String u = user(ex);
        Map<String, String> f = form(ex);
        String date = f.getOrDefault("date", "");
        if (date.isBlank()) date = today();
        LocalDate.parse(date);   // throws if the format is wrong
        SleepEntry e = new SleepEntry(u, date, need(f, "bedTime"), need(f, "wakeTime"), Integer.parseInt(need(f, "quality")));
        s.sleep.log(e);
        Http.sendObject(ex, 200, Json.map("ok", true, "id", e.getId(),
                "hours", Math.round(e.getDurationHours() * 100) / 100.0));
    }

    private void deleteSleep(HttpExchange ex) throws Exception {
        String u = user(ex);
        s.sleep.delete(u, need(form(ex), "id"));
        Http.sendJson(ex, 200, Http.json("ok", true));
    }

    private static Integer minutes(String hhmm) {
        if (hhmm == null || hhmm.isBlank()) return null;
        java.time.LocalTime t = java.time.LocalTime.parse(hhmm.trim());
        return t.getHour() * 60 + t.getMinute();
    }

    private void saveSchedule(HttpExchange ex) throws Exception {
        String u = user(ex);
        Map<String, String> f = form(ex);
        Set<String> days = new LinkedHashSet<>();
        String raw = f.getOrDefault("days", "");
        if (!raw.isBlank()) days.addAll(Arrays.asList(raw.split(",")));
        String id = f.getOrDefault("id", "");
        Integer bed = minutes(f.get("bedTime")), wake = minutes(f.get("wakeTime"));
        SleepSchedule sc = id.isBlank()
                ? new SleepSchedule(u, days, bed, wake, flag(f, "bedAlarm"), flag(f, "wakeAlarm"))
                : new SleepSchedule(id, u, days, bed, wake, flag(f, "bedAlarm"), flag(f, "wakeAlarm"));
        s.sleep.saveSchedule(sc);
        Http.sendObject(ex, 200, Json.map("ok", true, "schedule", scheduleMap(sc)));
    }

    private void deleteSchedule(HttpExchange ex) throws Exception {
        String u = user(ex);
        s.sleep.deleteSchedule(u, need(form(ex), "id"));
        Http.sendJson(ex, 200, Http.json("ok", true));
    }

    // =====================================================================
    // PROGRESS and SUGGESTIONS
    // =====================================================================
    private void progress(HttpExchange ex) throws Exception {
        String u = user(ex);
        Map<String, Object> goals = goalsMap(u, s.profiles.find(u).orElse(null));
        Http.sendObject(ex, 200, s.progress.report(u, ((Integer) goals.get("calories")).doubleValue(),
                (Double) goals.get("waterLitres"), (Double) goals.get("sleepHours")));
    }

    /** Logging streak and the last 18 weeks of activity for the calendar heatmap. */
    private void streak(HttpExchange ex) throws Exception {
        String u = user(ex);
        Http.sendObject(ex, 200, s.progress.activityCalendar(u, LocalDate.now(RamadanService.TIME_ZONE), 18 * 7));
    }

    private static Map<String, Object> weightMap(WeightLog log) {
        return Json.map("id", log.getId(), "date", log.getDate().toString(), "kg", log.getKg());
    }

    private void weightHistory(HttpExchange ex) throws Exception {
        String u = user(ex);
        List<WeightLog> logs = s.weights.recent(u, 60);
        Collections.reverse(logs);
        List<Map<String, Object>> out = new ArrayList<>();
        for (WeightLog log : logs) out.add(weightMap(log));
        Http.sendObject(ex, 200, Json.map("weights", out));
    }

    private void logWeight(HttpExchange ex) throws Exception {
        String u = user(ex);
        Map<String, String> fields = form(ex);
        String rawDate = fields.getOrDefault("date", "").trim();
        LocalDate date = rawDate.isEmpty() ? LocalDate.now(RamadanService.TIME_ZONE) : LocalDate.parse(rawDate);
        if (date.isAfter(LocalDate.now(RamadanService.TIME_ZONE))) {
            throw new IllegalArgumentException("Weight can only be logged for today or an earlier date.");
        }
        WeightLog saved = s.weights.save(u, date, num(fields, "kg"));
        Http.sendObject(ex, 200, Json.map("ok", true, "weight", weightMap(saved)));
    }

    private void weeklyReport(HttpExchange ex) throws Exception {
        String u = user(ex);
        String rawDate = query(ex).getOrDefault("date", "").trim();
        LocalDate date = rawDate.isEmpty() ? LocalDate.now(RamadanService.TIME_ZONE) : LocalDate.parse(rawDate);
        Map<String, Object> report = s.weeklyReport.report(u, date);
        report.put("warnings", s.overwork.currentWeekWarnings(u));
        report.putAll(s.catchups.currentWeekSummary(u));
        Http.sendObject(ex, 200, report);
    }

    /** /api/suggestions?type=food or type=workout */
    private void suggestions(HttpExchange ex) throws Exception {
        String u = user(ex);
        String type = query(ex).getOrDefault("type", "food");
        UserProfile profile = s.profiles.find(u).orElse(new UserProfile(u));
        List<Suggestion> list;
        String mealType = query(ex).getOrDefault("mealType", SuggestionEngine.currentMealType());
        boolean ramadanMode = isRamadanMode(u);
        String todaysSplit = "workout".equals(type) ? s.workouts.todaysSplit(u) : null;
        boolean reduceSets = ramadanMode && WorkoutService.isRamadanStrengthDay(todaysSplit);
        if ("workout".equals(type)) {
            list = SuggestionEngine.workoutSuggestions(profile, todaysSplit, 8);
        } else {
            int kcal = (Integer) goalsMap(u, s.profiles.find(u).orElse(null)).get("calories");
            list = SuggestionEngine.foodSuggestions(profile, kcal, 8, s.desiFoods, mealType);
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (Suggestion sg : list) {
            Map<String, Object> m = Json.map("title", sg.getTitle(), "detail", sg.getDetail(), "reason", sg.getReason());
            if (sg.getFood() != null) m.put("food", foodMap(sg.getFood()));
            if (sg.getWorkout() != null) {
                Map<String, Object> exercise = exerciseMap(sg.getWorkout());
                if (reduceSets) {
                    exercise.put("setsReps", WorkoutService.reduceSetsForRamadan(sg.getWorkout().getDefaultSetsReps()));
                }
                if (ramadanMode) {
                    String tips = sg.getWorkout().getInstructions();
                    exercise.put("tips", tips.isBlank() ? WorkoutService.RAMADAN_TIP
                            : tips + " " + WorkoutService.RAMADAN_TIP);
                }
                m.put("exercise", exercise);
                m.put("tags", sg.getTags());
            }
            out.add(m);
        }
        Http.sendObject(ex, 200, Json.map("type", type, "suggestions", out, "mealType", mealType,
                "goal", profile.getGoal(), "todaysSplit", todaysSplit,
                "intensity", ramadanMode && "workout".equals(type) ? "Moderate" : ""));
    }

    private void ramadanSuggestions(HttpExchange ex) throws Exception {
        String u = user(ex);
        if (!isRamadanMode(u)) {
            throw new IllegalArgumentException("Ramadan suggestions are available only while Ramadan mode is active.");
        }
        String meal = need(query(ex), "meal").toLowerCase(Locale.ROOT);
        if (!"sehri".equals(meal) && !"iftar".equals(meal)) {
            throw new IllegalArgumentException("Choose meal=sehri or meal=iftar.");
        }
        UserProfile profile = s.profiles.find(u).orElse(new UserProfile(u));
        List<Map<String, Object>> foods = new ArrayList<>();
        for (DesiFood food : SuggestionEngine.ramadanFoodSuggestions(s.desiFoods, meal, profile.getGoal(), 8)) {
            Map<String, Object> item = foodMap(food.toFoodItem());
            item.put("tags", food.getTags());
            foods.add(item);
        }
        Http.sendObject(ex, 200, Json.map("meal", meal, "goal", profile.getGoal(), "foods", foods));
    }

    // =====================================================================
    // Built-in chat agent
    // =====================================================================
    private static Map<String, Object> chatMap(ChatMessage m) {
        return Json.map("id", m.getId(), "role", m.getRole(), "text", m.getText(), "source", m.getSource());
    }

    private void chatHistory(HttpExchange ex) throws Exception {
        String u = user(ex);
        List<Map<String, Object>> list = new ArrayList<>();
        for (ChatMessage m : s.chat.history(u, 50)) list.add(chatMap(m));
        Http.sendObject(ex, 200, Json.map("username", u, "messages", list, "agent", "builtin"));
    }

    private void chatSend(HttpExchange ex) throws Exception {
        Map<String, String> fields = form(ex);
        String u = user(ex);
        if (fields.get("username") != null && !u.equals(fields.get("username"))) {
            throw new IllegalArgumentException("Signed-in account changed. Please try again.");
        }
        ChatService.ChatResult result = s.chat.send(u, fields.get("message"));
        Http.sendObject(ex, 200, Json.map("username", u, "reply", chatMap(result.reply()), "actions", result.actions()));
    }

    private void chatClear(HttpExchange ex) throws Exception {
        Map<String, String> fields = form(ex);
        String u = user(ex);
        if (fields.get("username") != null && !u.equals(fields.get("username"))) {
            throw new IllegalArgumentException("Signed-in account changed. Please try again.");
        }
        s.chat.clear(u);
        Http.sendObject(ex, 200, Json.map("ok", true, "username", u));
    }

    private void updateGoal(HttpExchange ex) throws Exception {
        String u = user(ex);
        Map<String, String> fields = form(ex);
        String type = need(fields, "goalType");
        Object previousValue = goalsMap(u, s.profiles.find(u).orElse(null)).get(type);
        Double value = flag(fields, "clear") ? null : num(fields, "value");
        GoalService.GoalChange change = s.goals.set(u, type, value);
        Map<String, Object> result = Json.map("ok", true, "previousValue", previousValue,
                "previousOverride", change.previousOverride(),
                "goals", goalsMap(u, s.profiles.find(u).orElse(null)));
        Http.sendObject(ex, 200, result);
    }

    private void undoFoodTeaching(HttpExchange ex) throws Exception {
        String u = user(ex);
        Map<String, String> fields = form(ex);
        if (fields.get("username") != null && !u.equals(fields.get("username"))) {
            throw new IllegalArgumentException("Signed-in account changed. Please try again.");
        }
        s.chat.undoFoodTeaching(u, fields);
        Http.sendObject(ex, 200, Json.map("ok", true, "username", u));
    }
}
