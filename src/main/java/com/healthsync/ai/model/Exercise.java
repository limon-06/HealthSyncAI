package com.healthsync.ai.model;

import com.healthsync.ai.storage.Storable;

/** An exercise from the catalog (or from Free Exercise DB) that can be added to a workout plan. */
public class Exercise implements Storable {
    private final String id;
    private final String name;
    private final String muscleGroup;
    private final String equipment;
    private final String level;           // beginner, intermediate, expert
    private final String instructions;
    private final String defaultSetsReps;   // e.g. "3x10"

    /** Constructor 1: uses the default "3x10". */
    public Exercise(String id, String name, String muscleGroup, String equipment, String level, String instructions) {
        this(id, name, muscleGroup, equipment, level, instructions, "3x10");
    }

    /** Constructor 2 (overloading): with its own sets and reps. */
    public Exercise(String id, String name, String muscleGroup, String equipment, String level,
                    String instructions, String defaultSetsReps) {
        this.defaultSetsReps = defaultSetsReps == null || defaultSetsReps.isBlank() ? "3x10" : defaultSetsReps;
        this.id = id;
        this.name = name;
        this.muscleGroup = muscleGroup;
        this.equipment = equipment;
        this.level = level;
        this.instructions = instructions;
    }

    public static Exercise fromFields(String[] f) {
        return new Exercise(f[0], f[1], f[2], f[3], f[4], f[5], f.length > 6 ? f[6] : "3x10");
    }

    public String getId() { return id; }
    public String getName() { return name; }
    public String getMuscleGroup() { return muscleGroup; }
    public String getEquipment() { return equipment; }
    public String getLevel() { return level; }
    public String getInstructions() { return instructions; }
    public String getDefaultSetsReps() { return defaultSetsReps; }

    @Override public String getKey() { return id; }

    @Override
    public String[] toFields() {
        return new String[]{id, name, muscleGroup, equipment, level, instructions, defaultSetsReps};
    }

    @Override
    public String toString() {
        return name + " (" + muscleGroup + ")";
    }
}
