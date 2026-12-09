package com.healthsync.ai.service;

import com.healthsync.ai.model.RamadanWaterLog;
import com.healthsync.ai.storage.TextFileStore;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/** Stores Ramadan water slots and keeps the normal daily hydration total synchronized. */
public final class RamadanWaterService {
    private static final String FILE = "ramadan-water.txt";
    private static final String[] SLOTS = {"iftar", "taraweeh", "beforeSleep", "sehri"};
    private static final int[] WEIGHTS = {2, 3, 1, 2};

    private final TextFileStore store;
    private final NutritionService nutrition;

    public RamadanWaterService(TextFileStore store, NutritionService nutrition) {
        this.store = store;
        this.nutrition = nutrition;
    }

    public RamadanWaterLog get(String username, String date) throws IOException {
        for (String[] row : store.readAll(FILE)) {
            if (row.length >= 2 && row[0].equals(username) && row[1].equals(date)) {
                return RamadanWaterLog.fromFields(row);
            }
        }
        return new RamadanWaterLog(username, date, 0, 0, 0, 0);
    }

    /** Allocates the rounded whole-cup goal proportionally, with remainder cups assigned deterministically. */
    public static Map<String, Integer> slotTargets(double dailyWaterGoalCups) {
        int total = (int) Math.round(Math.max(0, dailyWaterGoalCups));
        int[] targets = new int[SLOTS.length];
        double[] remainders = new double[SLOTS.length];
        int assigned = 0;
        for (int i = 0; i < SLOTS.length; i++) {
            double exact = total * WEIGHTS[i] / 8.0;
            targets[i] = (int) Math.floor(exact);
            remainders[i] = exact - targets[i];
            assigned += targets[i];
        }
        while (assigned < total) {
            int best = 0;
            for (int i = 1; i < remainders.length; i++) {
                if (remainders[i] > remainders[best]) best = i;
            }
            targets[best]++;
            remainders[best] = -1;
            assigned++;
        }
        Map<String, Integer> result = new LinkedHashMap<>();
        for (int i = 0; i < SLOTS.length; i++) result.put(SLOTS[i], targets[i]);
        return result;
    }

    public synchronized RamadanWaterLog addCup(String username, String date, String slot) throws IOException {
        String normalizedSlot = RamadanWaterLog.normalizeSlot(slot);
        RamadanWaterLog log = get(username, date);
        log.addCup(normalizedSlot);

        int previousTotal = nutrition.cups(username, date);
        if (previousTotal >= 10_000) throw new IllegalArgumentException("Daily water cup limit reached.");
        try {
            nutrition.changeCups(username, date, 1);
        } catch (IOException | RuntimeException failure) {
            restoreHydration(username, date, previousTotal, failure);
            throw failure;
        }

        try {
            if (!store.updateByFields(FILE, new String[]{username, date}, log)) store.append(FILE, log);
        } catch (IOException failure) {
            restoreHydration(username, date, previousTotal, failure);
            throw failure;
        }
        return log;
    }

    private void restoreHydration(String username, String date, int previousTotal, Exception failure) {
        try {
            int currentTotal = nutrition.cups(username, date);
            int difference = previousTotal - currentTotal;
            if (difference != 0) nutrition.changeCups(username, date, difference);
        } catch (IOException | RuntimeException rollbackFailure) {
            failure.addSuppressed(rollbackFailure);
        }
    }
}
