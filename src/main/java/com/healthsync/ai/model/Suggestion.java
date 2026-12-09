package com.healthsync.ai.model;

import java.util.List;

/** One row of smart suggestions. Exactly one of food / workout is set. */
public class Suggestion {
    private final String title;      // e.g. "Peanut Butter Toast"
    private final String detail;     // e.g. "2 slices · 390 kcal · 14 g protein"
    private final String reason;     // why it was picked
    private final FoodItem food;     // set for food suggestions
    private final Exercise workout;  // set for workout suggestions
    private final List<String> tags; // muscle tags for workouts

    public Suggestion(String title, String detail, String reason, FoodItem food, Exercise workout, List<String> tags) {
        this.title = title == null ? "" : title;
        this.detail = detail == null ? "" : detail;
        this.reason = reason == null ? "" : reason;
        this.food = food;
        this.workout = workout;
        this.tags = tags == null ? List.of() : tags;
    }

    public String getTitle() { return title; }
    public String getDetail() { return detail; }
    public String getReason() { return reason; }
    public FoodItem getFood() { return food; }
    public Exercise getWorkout() { return workout; }
    public List<String> getTags() { return tags; }
}
