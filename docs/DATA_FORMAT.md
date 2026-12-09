# Data format

One record per line, columns separated by `|`. In the user-data files, every value is URL-encoded so special characters cannot break the file.
The first column is the record key (used for find / update / delete). `desi-foods.txt` is a read-only UTF-8 catalog whose values are not URL-encoded.

| File | Columns |
|---|---|
| users.txt | username, passwordHash, salt, createdDate |
| profiles.txt | username, name, age, gender, heightCm, weightKg, activityLevel, goal, pregnant, breastfeeding |
| meals.txt | id, username, date, mealType, foodName, servings, calories, protein, carbs, fat (per serving), servingLabel, imageUrl |
| hydration.txt | username_date, username, date, cups (1 cup = 250 ml) |
| workouts.txt | id, username, date, name, group, setsReps, done, tips |
| weekly-split.txt | username, sunday, monday, tuesday, wednesday, thursday, friday, saturday |
| sleep-logs.txt | id, username, date, bedTime, wakeTime, quality |
| sleep-schedule.txt | id, username, days (e.g. MON,TUE), bedMinutes, wakeMinutes (-1 = not set), bedAlarm, wakeAlarm |
| chat-history.txt | id, username, date, role (user/model), text, source (`builtin` for Chat Agent replies; blank for user messages) |
| chat-foods.txt | key (`username::normalizedFoodName`), username, name, aliases, unit, calories, carbs, protein, fat, kcalPer100g, gramsPerUnit |
| chat-goals.txt | username, calories, waterCups, sleepHours, workoutMinutes (blank values use profile defaults) |
| progress-history.txt | username_date, username, date, calories, waterLitres, sleepHours (empty = nothing logged) |
| body-weights.txt | id, username, date, kg |
| catchups.txt | id, username, weekStart, originalDate, exercise, status (`PENDING`/`DONE`/`EXPIRED`) |
| ramadan.txt | username, enabled, startDate, sehriTime, iftarTime, confirmedSafety |
| ramadan-water.txt | username, date, iftar, taraweeh, beforeSleep, sehri |
| desi-foods.txt | id, name, banglaName, aliases, category, servingLabel, servingGrams, kcal, protein, carbs, fat, tags, confidence |

Allowed values: gender `Male`/`Female`; activity level `Sedentary`, `Lightly Active`, `Moderately Active`, `Very Active`, `Extra Active`;
goal `Lose Weight`, `Gain Muscle`, `Maintain Weight`, `Improve Endurance`, `Improve Overall Health`.

In the desi catalog, `aliases` and `tags` are comma-separated lists. Nutrition values are per one serving.
Chat-taught food aliases are comma-separated. These food and goal records are scoped to one username.
Ramadan settings use manually entered Bangladesh time (`Asia/Dhaka`); date and time values are stored with the same URL encoding as other user-data files.
Ramadan water values are whole cups per slot. Each logged slot cup is also added to `hydration.txt` so the existing daily totals stay synchronized.
Body-weight entries are one per user per date; saving the same date updates that entry and the profile's current weight.
Catch-up entries are created on demand for missed workouts. Their matching `workouts.txt` row shares the catch-up ID and stores the due date and checkbox state.
The weekly check-in starts on Saturday, counts only dates through today, and skips untracked metrics when calculating its score.
Weekly metric scores use 100 points for good, 50 for OK, and 0 for low. Calories and water use good/OK bands of 75%/50% of tracked days; sleep uses 100%/80% of its goal; workouts use completion of all-but-one/at-least-half of planned training days. Endurance reports give workouts 40% and weight 5%; other goals use a neutral 5% weight metric. Under-18, pregnant, and breastfeeding profiles are not scored on weight change.
