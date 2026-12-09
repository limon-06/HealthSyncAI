package com.healthsync.ai.external;

import com.healthsync.ai.model.Exercise;
import com.healthsync.ai.service.ExerciseCatalog;
import com.healthsync.ai.util.Json;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Downloads the Free Exercise DB (github.com/yuhonas/free-exercise-db) and fills the ExerciseCatalog. */
public class FreeExerciseDbClient {
    private static final String API_URL =
            "https://raw.githubusercontent.com/yuhonas/free-exercise-db/main/dist/exercises.json";

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    /** Starts the download in the background so the server starts at once. If it fails the built-in list stays. */
    public void loadInBackground(ExerciseCatalog catalog) {
        Thread t = new Thread(() -> {
            try {
                List<Exercise> list = fetch();
                catalog.setExercises(list);
                System.out.println("Loaded " + list.size() + " exercises from Free Exercise DB.");
            } catch (Exception e) {
                System.out.println("Free Exercise DB not available (" + e.getMessage() + "). Using the built-in exercise list.");
            }
        }, "exercise-db-loader");
        t.setDaemon(true);
        t.start();
    }

    public List<Exercise> fetch() throws IOException {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(API_URL)).timeout(Duration.ofSeconds(30))
                    .header("User-Agent", "HealthSyncAI-Web").GET().build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200) throw new IOException("HTTP " + res.statusCode());
            return parse(res.body());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Download was interrupted", e);
        }
    }

    static List<Exercise> parse(String json) {
        List<Exercise> out = new ArrayList<>();
        List<?> array = Json.asList(Json.parse(json));
        if (array == null) return out;
        for (Object o : array) {
            String name = Json.str(o, "name");
            if (name.isEmpty()) continue;
            List<?> primary = Json.asList(Json.asMap(o).get("primaryMuscles"));
            String rawPrimary = primary != null && !primary.isEmpty() ? String.valueOf(primary.get(0)) : "";
            List<?> instructions = Json.asList(Json.asMap(o).get("instructions"));
            String tip = instructions != null && !instructions.isEmpty() ? String.valueOf(instructions.get(0))
                    : capitalize(Json.str(o, "category"));
            out.add(new Exercise(Json.str(o, "id"), name, mapToFilterGroup(rawPrimary),
                    capitalize(Json.str(o, "equipment")), capitalize(Json.str(o, "level")), tip, "3x10"));
        }
        return out;
    }

    /** Maps the primary muscle to the filter chips (Arms, Legs, Back, Chest, Shoulders, Core). */
    static String mapToFilterGroup(String muscle) {
        return switch (muscle == null ? "" : muscle.toLowerCase(Locale.ROOT).trim()) {
            case "biceps", "triceps", "forearms" -> "Arms";
            case "quadriceps", "hamstrings", "calves", "glutes", "adductors", "abductors" -> "Legs";
            case "chest" -> "Chest";
            case "lats", "middle back", "lower back", "traps" -> "Back";
            case "shoulders", "neck" -> "Shoulders";
            default -> "Core";
        };
    }

    private static String capitalize(String text) {
        if (text == null || text.isEmpty() || text.equals("null")) return "";
        return text.substring(0, 1).toUpperCase(Locale.ROOT) + text.substring(1);
    }
}
