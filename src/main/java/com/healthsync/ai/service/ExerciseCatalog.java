package com.healthsync.ai.service;

import com.healthsync.ai.model.Exercise;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The exercises the workout search looks through. It starts with a small built-in list and is replaced
 * by the full Free Exercise DB list once that has been downloaded (see FreeExerciseDbClient).
 */
public class ExerciseCatalog {
    public static final String FILTER_ALL = "All";
    public static final List<String> FILTERS = List.of(FILTER_ALL, "Arms", "Legs", "Back", "Chest", "Shoulders", "Core");

    private volatile List<Exercise> exercises = fallback();
    private volatile boolean fromApi = false;

    private static Exercise local(int n, String name, String group, String setsReps) {
        return new Exercise("local_" + n, name, group, "", "", "Targets your " + group.toLowerCase(Locale.ROOT) + ".", setsReps);
    }

    // Local fallback (used when there is no internet)
    private static List<Exercise> fallback() {
        String[][] rows = {
                {"Bicep Curls", "Arms", "3x12"}, {"Tricep Pushdowns", "Arms", "3x15"}, {"Hammer Curls", "Arms", "3x10"},
                {"Skull Crushers", "Arms", "3x12"}, {"Preacher Curls", "Arms", "3x10"}, {"Tricep Dips", "Arms", "3x15"},
                {"Squats", "Legs", "4x12"}, {"Leg Extensions", "Legs", "3x15"}, {"Lunges", "Legs", "3x10"},
                {"Leg Press", "Legs", "4x10"}, {"Romanian Deadlifts", "Legs", "4x8"}, {"Calf Raises", "Legs", "4x20"},
                {"Bench Press", "Chest", "4x10"}, {"Incline Dumbbell Press", "Chest", "3x10"}, {"Chest Flyes", "Chest", "3x12"},
                {"Push-Ups", "Chest", "3x20"}, {"Pull-Ups", "Back", "3x8"}, {"Lat Pulldowns", "Back", "3x12"},
                {"Bent Over Rows", "Back", "4x10"}, {"Deadlifts", "Back", "1x5"}, {"Overhead Press", "Shoulders", "4x8"},
                {"Lateral Raises", "Shoulders", "3x15"}, {"Plank Hold", "Core", "3x60 sec"}, {"Hanging Leg Raises", "Core", "3x12"}
        };
        List<Exercise> list = new ArrayList<>();
        for (int i = 0; i < rows.length; i++) list.add(local(i, rows[i][0], rows[i][1], rows[i][2]));
        return list;
    }

    /** Replaces the list with the downloaded exercises (ignored if the list is empty). */
    public void setExercises(List<Exercise> apiExercises) {
        if (apiExercises != null && !apiExercises.isEmpty()) {
            exercises = new ArrayList<>(apiExercises);
            fromApi = true;
        }
    }

    public boolean isFromApi() { return fromApi; }

    public int size() { return exercises.size(); }

    /** Exercises whose name or group contains the text, limited to the chosen group filter. Max 60 results. */
    public List<Exercise> search(String query, String filter) {
        String text = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        List<Exercise> results = new ArrayList<>();
        for (Exercise e : exercises) {
            boolean groupOk = filter == null || filter.isBlank() || FILTER_ALL.equals(filter)
                    || e.getMuscleGroup().equalsIgnoreCase(filter);
            boolean textOk = text.isEmpty()
                    || e.getName().toLowerCase(Locale.ROOT).contains(text)
                    || e.getMuscleGroup().toLowerCase(Locale.ROOT).contains(text);
            if (groupOk && textOk) results.add(e);
            if (results.size() >= 60) break;
        }
        return results;
    }
}
