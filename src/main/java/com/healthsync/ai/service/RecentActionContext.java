package com.healthsync.ai.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Keeps one short-lived action batch for each signed-in user. */
final class RecentActionContext {
    private static final Duration LIFETIME = Duration.ofMinutes(5);

    private final Clock clock;
    private final Map<String, Batch> batches = new ConcurrentHashMap<>();

    RecentActionContext() {
        this(Clock.systemUTC());
    }

    RecentActionContext(Clock clock) {
        this.clock = clock;
    }

    void remember(String username, List<Map<String, Object>> actions) {
        if (actions.isEmpty()) {
            batches.remove(username);
            return;
        }
        List<Map<String, Object>> copy = new ArrayList<>();
        for (Map<String, Object> action : actions) {
            copy.add(Collections.unmodifiableMap(new LinkedHashMap<>(action)));
        }
        batches.put(username, new Batch(clock.instant(), List.copyOf(copy)));
    }

    List<Map<String, Object>> get(String username) {
        Batch batch = batches.get(username);
        if (batch == null) return List.of();
        if (!clock.instant().isBefore(batch.createdAt().plus(LIFETIME))) {
            batches.remove(username, batch);
            return List.of();
        }
        return batch.actions();
    }

    void clear(String username) {
        batches.remove(username);
    }

    private record Batch(Instant createdAt, List<Map<String, Object>> actions) { }
}
