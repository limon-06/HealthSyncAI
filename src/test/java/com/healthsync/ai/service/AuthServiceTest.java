package com.healthsync.ai.service;

import com.healthsync.ai.storage.TextFileStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.*;

class AuthServiceTest {
    @TempDir Path directory;

    /** A clock the test can move forward by hand. */
    private static class MovableClock extends Clock {
        Instant now = Instant.parse("2026-01-01T00:00:00Z");
        @Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    @Test
    void sessionsExpireAfterTheirLifetime() throws Exception {
        MovableClock clock = new MovableClock();
        AuthService auth = new AuthService(new TextFileStore(directory.toString()), clock);
        auth.register("rafi_01", "secret123");
        String token = auth.login("rafi_01", "secret123");
        assertEquals("rafi_01", auth.getUsername(token));

        clock.now = clock.now.plus(AuthService.SESSION_LIFETIME).plusSeconds(1);
        assertNull(auth.getUsername(token));
    }

    @Test
    void locksTheAccountAfterTooManyWrongPasswords() throws Exception {
        MovableClock clock = new MovableClock();
        AuthService auth = new AuthService(new TextFileStore(directory.toString()), clock);
        auth.register("nila_02", "secret123");
        for (int i = 0; i < AuthService.MAX_FAILED_LOGINS; i++) {
            assertThrows(AuthService.AuthException.class, () -> auth.login("nila_02", "wrong"));
        }
        AuthService.AuthException locked =
                assertThrows(AuthService.AuthException.class, () -> auth.login("nila_02", "secret123"));
        assertTrue(locked.getMessage().contains("Too many"));

        clock.now = clock.now.plus(AuthService.LOCK_TIME).plus(Duration.ofSeconds(1));
        assertNotNull(auth.login("nila_02", "secret123"));
    }

    @Test
    void rejectsBadUsernamesAndShortPasswords() throws Exception {
        AuthService auth = new AuthService(new TextFileStore(directory.toString()));
        assertThrows(AuthService.AuthException.class, () -> auth.register("a", "secret123"));
        assertThrows(AuthService.AuthException.class, () -> auth.register("valid_name", "123"));
        auth.register("valid_name", "secret123");
        assertThrows(AuthService.AuthException.class, () -> auth.register("VALID_NAME", "secret123"));
    }
}
