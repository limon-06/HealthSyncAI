package com.healthsync.ai.model;

import com.healthsync.ai.storage.Storable;

import java.util.List;

/** A user's body details and goal. Fields are private (encapsulation) and validated in setters. */
public class UserProfile implements Storable {
    // Allowed values (same options as the HealthSync Android app)
    public static final String ACTIVITY_SEDENTARY = "Sedentary";
    public static final String ACTIVITY_LIGHTLY_ACTIVE = "Lightly Active";
    public static final String ACTIVITY_MODERATELY_ACTIVE = "Moderately Active";
    public static final String ACTIVITY_VERY_ACTIVE = "Very Active";
    public static final String ACTIVITY_EXTRA_ACTIVE = "Extra Active";

    public static final String GOAL_LOSE_WEIGHT = "Lose Weight";
    public static final String GOAL_GAIN_MUSCLE = "Gain Muscle";
    public static final String GOAL_MAINTAIN_WEIGHT = "Maintain Weight";
    public static final String GOAL_IMPROVE_ENDURANCE = "Improve Endurance";
    public static final String GOAL_IMPROVE_OVERALL_HEALTH = "Improve Overall Health";

    public static final List<String> GENDERS = List.of("Male", "Female");
    public static final List<String> ACTIVITY_LEVELS = List.of(ACTIVITY_SEDENTARY, ACTIVITY_LIGHTLY_ACTIVE,
            ACTIVITY_MODERATELY_ACTIVE, ACTIVITY_VERY_ACTIVE, ACTIVITY_EXTRA_ACTIVE);
    public static final List<String> GOALS = List.of(GOAL_LOSE_WEIGHT, GOAL_GAIN_MUSCLE, GOAL_MAINTAIN_WEIGHT,
            GOAL_IMPROVE_ENDURANCE, GOAL_IMPROVE_OVERALL_HEALTH);

    private final String username;
    private String name;
    private int age;
    private String gender;          // Male, Female
    private double heightCm;
    private double weightKg;
    private String activityLevel;   // one of ACTIVITY_LEVELS
    private String goal;            // one of GOALS
    private boolean pregnant;       // only for Female
    private boolean breastfeeding;  // only for Female

    /** Constructor 1: a brand-new profile with sensible defaults. */
    public UserProfile(String username) {
        this(username, "", 25, "Male", 170, 65, ACTIVITY_MODERATELY_ACTIVE, GOAL_MAINTAIN_WEIGHT);
    }

    /** Constructor 2 (overloading): a full profile. */
    public UserProfile(String username, String name, int age, String gender,
                       double heightCm, double weightKg, String activityLevel, String goal) {
        this(username, name, age, gender, heightCm, weightKg, activityLevel, goal, false, false);
    }

    /** Constructor 3 (overloading): a full profile including pregnancy / breastfeeding (Female only). */
    public UserProfile(String username, String name, int age, String gender,
                       double heightCm, double weightKg, String activityLevel, String goal,
                       boolean pregnant, boolean breastfeeding) {
        this.username = username;
        setName(name);
        setAge(age);
        setGender(gender);
        setHeightCm(heightCm);
        setWeightKg(weightKg);
        setActivityLevel(activityLevel);
        setGoal(goal);
        setPregnant(pregnant);
        setBreastfeeding(breastfeeding);
    }

    public static UserProfile fromFields(String[] f) {
        boolean preg = f.length > 8 && Boolean.parseBoolean(f[8]);
        boolean nurse = f.length > 9 && Boolean.parseBoolean(f[9]);
        return new UserProfile(f[0], f[1], Integer.parseInt(f[2]), f[3],
                Double.parseDouble(f[4]), Double.parseDouble(f[5]), f[6], f[7], preg, nurse);
    }

    public String getUsername() { return username; }
    public String getName() { return name; }
    public int getAge() { return age; }
    public String getGender() { return gender; }
    public double getHeightCm() { return heightCm; }
    public double getWeightKg() { return weightKg; }
    public String getActivityLevel() { return activityLevel; }
    public String getGoal() { return goal; }
    public boolean isPregnant() { return pregnant; }
    public boolean isBreastfeeding() { return breastfeeding; }

    public void setName(String name) {
        String n = name == null ? "" : name.trim();
        if (n.length() > 60) throw new IllegalArgumentException("Name is too long (max 60 characters).");
        this.name = n;
    }

    public void setGender(String gender) {
        if (!GENDERS.contains(gender)) throw new IllegalArgumentException("Gender must be Male or Female.");
        this.gender = gender;
        if (!"Female".equals(gender)) {      // these only apply to women
            this.pregnant = false;
            this.breastfeeding = false;
        }
    }

    public void setActivityLevel(String activityLevel) {
        if (!ACTIVITY_LEVELS.contains(activityLevel)) throw new IllegalArgumentException("Please choose an activity level.");
        this.activityLevel = activityLevel;
    }

    public void setGoal(String goal) {
        if (!GOALS.contains(goal)) throw new IllegalArgumentException("Please choose a goal.");
        this.goal = goal;
    }

    public void setPregnant(boolean pregnant) { this.pregnant = pregnant && "Female".equals(gender); }

    public void setBreastfeeding(boolean breastfeeding) { this.breastfeeding = breastfeeding && "Female".equals(gender); }

    public void setAge(int age) {
        if (age < 10 || age > 100) throw new IllegalArgumentException("Age must be between 10 and 100.");
        this.age = age;
    }

    public void setHeightCm(double heightCm) {
        if (heightCm < 100 || heightCm > 250) throw new IllegalArgumentException("Height must be between 100 and 250 cm.");
        this.heightCm = heightCm;
    }

    public void setWeightKg(double weightKg) {
        if (!Double.isFinite(weightKg) || weightKg < 20 || weightKg > 300) {
            throw new IllegalArgumentException("Weight must be between 20 and 300 kg.");
        }
        this.weightKg = weightKg;
    }

    @Override public String getKey() { return username; }

    @Override
    public String[] toFields() {
        return new String[]{username, name, String.valueOf(age), gender,
                String.valueOf(heightCm), String.valueOf(weightKg), activityLevel, goal,
                String.valueOf(pregnant), String.valueOf(breastfeeding)};
    }

    @Override
    public String toString() {   // method overriding
        return "UserProfile{" + username + ", " + age + "y, " + heightCm + "cm, " + weightKg + "kg, goal=" + goal + "}";
    }
}
