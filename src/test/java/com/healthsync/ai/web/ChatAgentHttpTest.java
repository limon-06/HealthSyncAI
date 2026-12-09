package com.healthsync.ai.web;

import com.healthsync.ai.service.ServiceHub;
import com.healthsync.ai.model.LoggedMeal;
import com.healthsync.ai.storage.TextFileStore;
import com.healthsync.ai.util.Json;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ChatAgentHttpTest {
    @TempDir Path directory;
    private HttpServer server;
    private HttpClient client;
    private String base;
    private String userCookie;
    private ServiceHub services;

    @BeforeEach
    void startServer() throws Exception {
        services = new ServiceHub(new TextFileStore(directory.toString()), false);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", new ApiHandler(services));
        server.start();
        base = "http://127.0.0.1:" + server.getAddress().getPort();
        client = HttpClient.newHttpClient();
        userCookie = signup("user_a");
    }

    @AfterEach
    void stopServer() {
        if (server != null) server.stop(0);
    }

    @Test
    void chatParsesAndLogsTheFullExampleThroughExistingEndpoints() throws Exception {
        String message = "I ate 2 plates rice with chicken, drank 3 glasses of water, did 10 pushups and slept 7 hours";
        Map<?, ?> first = chat(userCookie, message);
        Map<?, ?> second = chat(userCookie, message);
        List<?> actions = list(first.get("actions"));

        assertEquals(5, actions.size());
        assertEquals(actions, list(second.get("actions")));
        assertEquals(200, logActions(userCookie, actions));

        Map<?, ?> nutrition = object(request(userCookie, "GET", "/api/nutrition", null).body());
        Map<?, ?> totals = object(nutrition.get("totals"));
        assertEquals(565, number(totals.get("calories")));
        Map<?, ?> dashboard = object(request(userCookie, "GET", "/api/dashboard", null).body());
        assertEquals(3, number(object(dashboard.get("water")).get("cups")));
        assertEquals(7, number(object(dashboard.get("sleep")).get("hours")));
    }

    @Test
    void parsesFoodVariantsAndMixedWaterGoalThroughHttp() throws Exception {
        Map<?, ?> eggsAndBanana = chat(userCookie, "I had 3 eggs and a banana");
        assertEquals(2, list(eggsAndBanana.get("actions")).size());
        assertEquals(234, number(object(list(eggsAndBanana.get("actions")).get(0)).get("calories")));

        assertEquals(330, number(object(list(chat(userCookie, "200g chicken").get("actions")).get(0))
                .get("calories")));
        assertEquals(400, number(object(list(chat(userCookie, "dui plate bhat").get("actions")).get(0))
                .get("calories")));
        assertTrue(list(chat(userCookie, "hello").get("actions")).isEmpty());

        Map<?, ?> mixed = chat(userCookie, "I drank 3 glasses of water and set my water goal to 12");
        assertEquals(2, list(mixed.get("actions")).size());
        assertEquals(List.of("water", "goal"), list(mixed.get("actions")).stream()
                .map(item -> object(item).get("type")).toList());
    }

    @Test
    void futureTenseNeedsOneTurnConfirmationBeforeReturningActions() throws Exception {
        Map<?, ?> planned = chat(userCookie, "ami 1 plate bhat khabo");
        assertTrue(list(planned.get("actions")).isEmpty());
        assertTrue(((String) object(planned.get("reply")).get("text")).contains("Log it now as planned?"));

        Map<?, ?> confirmed = chat(userCookie, "yes");
        assertEquals(1, list(confirmed.get("actions")).size());
        assertEquals("Rice", object(list(confirmed.get("actions")).get(0)).get("name"));

        Map<?, ?> secondPlan = chat(userCookie, "ami 2 glass pani khabo");
        assertTrue(list(secondPlan.get("actions")).isEmpty());
        Map<?, ?> cancelled = chat(userCookie, "na");
        assertTrue(list(cancelled.get("actions")).isEmpty());
        assertTrue(((String) object(cancelled.get("reply")).get("text")).contains("won't log"));
    }

    @Test
    void followsUpOnRecentFoodAndUndoesOnlyForTheOwningUser() throws Exception {
        Map<?, ?> first = chat(userCookie, "I ate 2 plates rice");
        Map<?, ?> firstFood = object(list(first.get("actions")).get(0));
        assertEquals("Rice", firstFood.get("name"));

        Map<?, ?> repeat = chat(userCookie, "ar ekta");
        assertEquals(firstFood, object(list(repeat.get("actions")).get(0)));

        Map<?, ?> corrected = chat(userCookie, "ota na, 3 ta");
        Map<?, ?> replacement = object(list(corrected.get("actions")).get(0));
        assertEquals("replace_last_food", replacement.get("type"));
        Map<?, ?> correctedFood = object(replacement.get("food"));
        assertEquals("3 pieces", correctedFood.get("quantity"));
        assertEquals(600, number(correctedFood.get("calories")));

        Map<?, ?> englishRepeat = chat(userCookie, "one more");
        assertEquals("3 pieces", object(list(englishRepeat.get("actions")).get(0)).get("quantity"));

        Map<?, ?> otherUser = chat(signup("user_b"), "one more");
        assertTrue(list(otherUser.get("actions")).isEmpty());
        assertTrue(((String) object(otherUser.get("reply")).get("text")).contains("no recent item"));

        Map<?, ?> stop = chat(userCookie, "ajke ar na");
        assertTrue(list(stop.get("actions")).isEmpty());
        assertTrue(((String) object(stop.get("reply")).get("text")).contains("nothing changed"));

        Map<?, ?> undone = chat(userCookie, "ager ta delete koro");
        assertEquals("undo_last_batch", object(list(undone.get("actions")).get(0)).get("type"));
        Map<?, ?> nothingToUndo = chat(userCookie, "undo");
        assertTrue(list(nothingToUndo.get("actions")).isEmpty());
        assertTrue(((String) object(nothingToUndo.get("reply")).get("text")).contains("nothing recent"));

        chat(userCookie, "I had 2 eggs");
        Map<?, ?> secondCorrection = chat(userCookie, "no, 3 pieces");
        assertEquals("3 pieces", object(object(list(secondCorrection.get("actions")).get(0))
                .get("food")).get("quantity"));
        Map<?, ?> undo = chat(userCookie, "ulta koro");
        assertEquals("undo_last_batch", object(list(undo.get("actions")).get(0)).get("type"));

        Map<?, ?> water = chat(userCookie, "drank 2 glasses of water");
        Map<?, ?> repeatWater = chat(userCookie, "one more");
        assertEquals(object(list(water.get("actions")).get(0)),
                object(list(repeatWater.get("actions")).get(0)));
    }

    @Test
    void copiesYesterdaysFoodOnlyAfterConfirmation() throws Exception {
        String yesterday = LocalDate.now(com.healthsync.ai.service.RamadanService.TIME_ZONE)
                .minusDays(1).toString();
        services.nutrition.addMeal(new LoggedMeal("yesterday_meal", "user_a", yesterday, "dinner", "Rice",
                2, 200, 4, 50, 1, "2 plates", ""));

        Map<?, ?> prompt = chat(userCookie, "same as yesterday");
        assertTrue(list(prompt.get("actions")).isEmpty());
        assertTrue(((String) object(prompt.get("reply")).get("text")).contains("(yes/no)"));

        Map<?, ?> copied = chat(userCookie, "yes");
        Map<?, ?> food = object(list(copied.get("actions")).get(0));
        assertEquals("Rice", food.get("name"));
        assertEquals("2 plates", food.get("quantity"));
        assertEquals(400, number(food.get("calories")));
        assertEquals("dinner", food.get("mealType"));

        Map<?, ?> secondPrompt = chat(userCookie, "same as yesterday");
        assertTrue(list(secondPrompt.get("actions")).isEmpty());
        Map<?, ?> declined = chat(userCookie, "no");
        assertTrue(list(declined.get("actions")).isEmpty());
        assertTrue(((String) object(declined.get("reply")).get("text")).contains("won't copy"));

        Map<?, ?> otherUser = chat(signup("user_b"), "kal er moto");
        assertTrue(list(otherUser.get("actions")).isEmpty());
        assertTrue(((String) object(otherUser.get("reply")).get("text")).contains("couldn't find any food"));
    }

    @Test
    void fuzzyAmbiguityWaitsForTheSameUsersChoice() throws Exception {
        Map<?, ?> ambiguous = chat(userCookie, "I ate 1 spoon badamm");
        assertTrue(list(ambiguous.get("actions")).isEmpty());
        assertTrue(((String) object(ambiguous.get("reply")).get("text")).contains("Did you mean Almonds or Peanuts?"));

        String secondCookie = signup("user_b");
        Map<?, ?> otherUser = chat(secondCookie, "2");
        assertTrue(list(otherUser.get("actions")).isEmpty());

        Map<?, ?> retry = chat(userCookie, "hello");
        assertTrue(list(retry.get("actions")).isEmpty());
        assertTrue(((String) object(retry.get("reply")).get("text")).contains("Did you mean Almonds or Peanuts?"));

        Map<?, ?> selected = chat(userCookie, "2");
        assertEquals("Peanuts", object(list(selected.get("actions")).get(0)).get("name"));
    }

    @Test
    void learnsWordsAndClarificationChoicesPerUserAndCanForgetThem() throws Exception {
        Map<?, ?> lesson = chat(userCookie, "learn: nasta = roti");
        assertTrue(list(lesson.get("actions")).isEmpty());
        assertTrue(((String) object(lesson.get("reply")).get("text")).contains("Learned nasta = roti"));
        Map<?, ?> foodLesson = chat(userCookie, "learn: pitha = rice cake 120 kcal");
        assertTrue(list(foodLesson.get("actions")).isEmpty());
        assertTrue(((String) object(chat(userCookie, "my words").get("reply")).get("text"))
                .contains("pitha = rice cake (120 kcal)"));
        assertTrue(((String) object(chat(userCookie, "my words").get("reply")).get("text"))
                .contains("nasta = roti"));
        assertEquals("Roti", object(list(chat(userCookie, "I ate 2 pieces nasta").get("actions")).get(0))
                .get("name"));

        String secondCookie = signup("user_b");
        assertTrue(((String) object(chat(secondCookie, "my words").get("reply")).get("text"))
                .contains("haven't learned"));
        assertTrue(list(chat(secondCookie, "I ate 1 spoon badamm").get("actions")).isEmpty());
        assertTrue(((String) object(chat(userCookie, "I ate 1 spoon badamm").get("reply")).get("text"))
                .contains("Did you mean Almonds or Peanuts?"));
        assertEquals("Peanuts", object(list(chat(userCookie, "Peanuts").get("actions")).get(0)).get("name"));
        assertTrue(((String) object(chat(userCookie, "my words").get("reply")).get("text"))
                .contains("badamm = peanuts"));

        Map<?, ?> forgotten = chat(userCookie, "forget nasta");
        assertTrue(((String) object(forgotten.get("reply")).get("text")).contains("Forgot nasta"));
        assertFalse(((String) object(chat(userCookie, "my words").get("reply")).get("text"))
                .contains("nasta = roti"));
    }

    @Test
    void appliesGoalsRejectsUnsafeValuesAndDoesNotMutateForQuestions() throws Exception {
        Map<?, ?> valid = chat(userCookie, "set my calorie goal to 2500");
        Map<?, ?> goalAction = object(list(valid.get("actions")).get(0));
        Map<?, ?> updated = object(request(userCookie, "POST", "/api/goals/update",
                form("goalType", goalAction.get("goalType"), "value", goalAction.get("value"))).body());
        assertEquals(2000, number(updated.get("previousValue")));
        assertEquals(2500, number(object(updated.get("goals")).get("calories")));

        Map<?, ?> invalid = chat(userCookie, "set calorie goal to 50");
        assertTrue(list(invalid.get("actions")).isEmpty());
        assertTrue(((String) object(invalid.get("reply")).get("text")).contains("800"));
        assertEquals(400, request(userCookie, "POST", "/api/goals/update",
                form("goalType", "calories", "value", "50")).statusCode());

        Map<?, ?> question = chat(userCookie, "What should my calorie goal be?");
        assertTrue(list(question.get("actions")).isEmpty());
        Map<?, ?> profile = object(request(userCookie, "GET", "/api/profile", null).body());
        assertEquals(2500, number(object(profile.get("goals")).get("calories")));

        Map<?, ?> undone = object(request(userCookie, "POST", "/api/goals/update",
                form("goalType", "calories", "clear", "true")).body());
        assertEquals(2000, number(object(undone.get("goals")).get("calories")));

        Map<?, ?> sleepGoal = object(list(chat(userCookie, "set sleep goal to 8.5").get("actions")).get(0));
        request(userCookie, "POST", "/api/goals/update",
                form("goalType", sleepGoal.get("goalType"), "value", sleepGoal.get("value")));
        assertEquals(8.5, number(object(request(userCookie, "GET", "/api/sleep", null).body()).get("goalHours")));

        Map<?, ?> workoutGoal = object(list(chat(userCookie, "set workout goal to 45").get("actions")).get(0));
        Map<?, ?> workoutResult = object(request(userCookie, "POST", "/api/goals/update",
                form("goalType", workoutGoal.get("goalType"), "value", workoutGoal.get("value"))).body());
        assertEquals(45, number(object(workoutResult.get("goals")).get("workoutMinutes")));
    }

    @Test
    void taughtFoodsStayPrivateAndEmptyOrUnknownMessagesAreSafe() throws Exception {
        Map<?, ?> lesson = chat(userCookie, "biriyani 1 plate 450 kcal protein 20 carbs 55 fat 18");
        assertEquals("food_taught", object(list(lesson.get("actions")).get(0)).get("type"));
        Map<?, ?> replacement = chat(userCookie, "biriyani 1 plate 400 kcal protein 18 carbs 50 fat 12");
        Map<?, ?> teachingAction = object(list(replacement.get("actions")).get(0));
        Map<?, ?> previous = object(teachingAction.get("previousFood"));
        assertEquals(200, request(userCookie, "POST", "/api/chat/food/undo",
                form("name", teachingAction.get("name"), "hadPrevious", "true",
                        "previousName", previous.get("name"),
                        "previousAliases", String.join(";", list(previous.get("aliases")).stream().map(String::valueOf).toList()),
                        "previousUnit", previous.get("unit"), "previousCalories", previous.get("calories"),
                        "previousCarbs", previous.get("carbs"), "previousProtein", previous.get("protein"),
                        "previousFat", previous.get("fat"), "previousKcalPer100g", previous.get("kcalPer100g"),
                        "previousGramsPerUnit", previous.get("gramsPerUnit"))).statusCode());
        Map<?, ?> eaten = chat(userCookie, "I ate 1 plate biriyani");
        assertEquals(450, number(object(list(eaten.get("actions")).get(0)).get("calories")));

        String secondCookie = signup("user_b");
        Map<?, ?> secondUserFood = chat(secondCookie, "I ate 1 plate biriyani");
        assertEquals(550, number(object(list(secondUserFood.get("actions")).get(0)).get("calories")));
        Map<?, ?> unknown = chat(secondCookie, "I ate dragonfruit");
        assertTrue(list(unknown.get("actions")).isEmpty());
        assertTrue(((String) object(unknown.get("reply")).get("text")).contains("Teach me"));

        Map<?, ?> empty = chat(userCookie, "");
        assertTrue(list(empty.get("actions")).isEmpty());
        assertFalse(((String) object(empty.get("reply")).get("text")).isBlank());
        assertEquals(200, request(userCookie, "POST", "/api/chat", "").statusCode());
    }

    private int logActions(String cookie, List<?> actions) throws Exception {
        for (Object value : actions) {
            Map<?, ?> action = object(value);
            String type = (String) action.get("type");
            switch (type) {
                case "food" -> assertEquals(200, request(cookie, "POST", "/api/meals/add", form(
                        "mealType", "snack", "name", action.get("name"), "servings", "1",
                        "servingLabel", action.get("quantity"), "kcal", action.get("calories"),
                        "carbs", action.get("carbs"), "protein", action.get("protein"), "fat", action.get("fat"))).statusCode());
                case "water" -> {
                    for (int i = 0; i < number(action.get("glasses")); i++) {
                        assertEquals(200, request(cookie, "POST", "/api/water/add", "").statusCode());
                    }
                }
                case "workout" -> {
                    Map<?, ?> added = object(request(cookie, "POST", "/api/workouts/add",
                            form("name", action.get("name"), "setsReps", "1x" + action.get("reps"))).body());
                    String id = (String) object(added.get("item")).get("id");
                    assertEquals(200, request(cookie, "POST", "/api/workouts/done", form("id", id, "done", "true")).statusCode());
                }
                case "sleep" -> assertEquals(200, request(cookie, "POST", "/api/sleep/log",
                        form("bedTime", "00:00", "wakeTime", "07:00", "quality", "3")).statusCode());
                default -> fail("Unexpected action type: " + type);
            }
        }
        return 200;
    }

    private Map<?, ?> chat(String cookie, String message) throws Exception {
        return object(request(cookie, "POST", "/api/chat", form("message", message)).body());
    }

    private String signup(String username) throws Exception {
        HttpResponse<String> response = request(null, "POST", "/api/signup",
                form("username", username, "password", "test-pass-123"));
        assertEquals(200, response.statusCode());
        return response.headers().firstValue("Set-Cookie").orElseThrow().split(";", 2)[0];
    }

    private HttpResponse<String> request(String cookie, String method, String path, String body) throws IOException, InterruptedException {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(base + path));
        if (cookie != null) builder.header("Cookie", cookie);
        if ("GET".equals(method)) builder.GET();
        else builder.header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body == null ? "" : body));
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static String form(Object... fields) {
        Map<String, String> values = new LinkedHashMap<>();
        for (int i = 0; i + 1 < fields.length; i += 2) {
            values.put(String.valueOf(fields[i]), String.valueOf(fields[i + 1]));
        }
        List<String> encoded = new ArrayList<>();
        values.forEach((key, value) -> encoded.add(encode(key) + "=" + encode(value)));
        return String.join("&", encoded);
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static Map<?, ?> object(Object value) {
        Map<?, ?> result = Json.asMap(value);
        if (result == null && value instanceof String text) result = Json.asMap(Json.parse(text));
        assertNotNull(result);
        return result;
    }

    private static List<?> list(Object value) {
        List<?> result = Json.asList(value);
        assertNotNull(result);
        return result;
    }

    private static double number(Object value) {
        assertInstanceOf(Number.class, value);
        return ((Number) value).doubleValue();
    }
}
