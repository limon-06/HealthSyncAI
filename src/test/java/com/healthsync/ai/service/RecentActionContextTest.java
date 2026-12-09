package com.healthsync.ai.service;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RecentActionContextTest {
    @Test
    void expiresActionBatchAtFiveMinutes() {
        MutableClock clock = new MutableClock(Instant.parse("2026-12-07T12:00:00Z"));
        RecentActionContext context = new RecentActionContext(clock);
        Map<String, Object> meal = Map.of("type", "food", "name", "Rice");
        context.remember("user_a", List.of(meal));

        clock.advance(Duration.ofMinutes(4).plusSeconds(59));
        assertEquals(List.of(meal), context.get("user_a"));
        clock.advance(Duration.ofSeconds(1));
        assertTrue(context.get("user_a").isEmpty());
    }

    @Test
    void keepsEachUsersRecentBatchSeparate() {
        RecentActionContext context = new RecentActionContext();
        Map<String, Object> rice = Map.of("type", "food", "name", "Rice");
        Map<String, Object> banana = Map.of("type", "food", "name", "Banana");

        context.remember("user_a", List.of(rice));
        context.remember("user_b", List.of(banana));

        assertEquals(List.of(rice), context.get("user_a"));
        assertEquals(List.of(banana), context.get("user_b"));
        context.clear("user_a");
        assertTrue(context.get("user_a").isEmpty());
        assertEquals(List.of(banana), context.get("user_b"));
    }

    private static final class MutableClock extends Clock {
        private final AtomicReference<Instant> instant;

        private MutableClock(Instant start) {
            instant = new AtomicReference<>(start);
        }

        private void advance(Duration duration) {
            instant.updateAndGet(value -> value.plus(duration));
        }

        @Override public ZoneId getZone() { return ZoneId.of("UTC"); }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return instant.get(); }
    }
}
