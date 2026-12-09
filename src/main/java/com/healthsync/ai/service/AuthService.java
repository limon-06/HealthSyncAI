package com.healthsync.ai.service;

import com.healthsync.ai.storage.Storable;
import com.healthsync.ai.storage.TextFileStore;

import java.io.IOException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** Handles registration, login, logout and session lookup. */
public class AuthService {

    /** Thrown for user mistakes such as a wrong password or a taken username. */
    public static class AuthException extends Exception {
        public AuthException(String message) {
            super(message);
        }
    }

    /** One line of users.txt: username | passwordHash | salt | createdDate */
    private static class UserAccount implements Storable {
        private final String username, passwordHash, salt, createdDate;

        UserAccount(String username, String passwordHash, String salt, String createdDate) {
            this.username = username;
            this.passwordHash = passwordHash;
            this.salt = salt;
            this.createdDate = createdDate;
        }

        @Override public String getKey() { return username; }
        @Override public String[] toFields() { return new String[]{username, passwordHash, salt, createdDate}; }
    }

    private static final String USERS_FILE = "users.txt";
    private final TextFileStore store;
    private final PasswordService passwords = new PasswordService();
    private final SecureRandom random = new SecureRandom();
    /** A logged-in browser: who it belongs to and when it stops being valid. */
    private record Session(String username, Instant expiresAt) { }

    /** Sessions last 7 days; after that the user has to log in again. */
    public static final Duration SESSION_LIFETIME = Duration.ofDays(7);
    /** After this many wrong passwords in a row the account is locked for LOCK_TIME. */
    static final int MAX_FAILED_LOGINS = 5;
    static final Duration LOCK_TIME = Duration.ofMinutes(5);

    private final Map<String, Session> sessions = new ConcurrentHashMap<>(); // token -> session
    private final Map<String, int[]> failedLogins = new ConcurrentHashMap<>(); // username -> {count}
    private final Map<String, Instant> lockedUntil = new ConcurrentHashMap<>();
    private final Clock clock;

    public AuthService(TextFileStore store) {
        this(store, Clock.systemUTC());
    }

    /** Tests pass a fixed clock so they can check expiry and lock-outs without waiting. */
    AuthService(TextFileStore store, Clock clock) {
        this.store = store;
        this.clock = clock;
    }

    public synchronized void register(String username, String password) throws AuthException, IOException {
        String name = clean(username);
        if (!name.matches("[a-z0-9_]{3,20}")) {
            throw new AuthException("Username must be 3-20 letters, numbers or underscores.");
        }
        if (password == null || password.length() < 6) {
            throw new AuthException("Password must be at least 6 characters.");
        }
        if (store.findByKey(USERS_FILE, name).isPresent()) {
            throw new AuthException("That username is already taken.");
        }
        String salt = passwords.newSalt();
        store.append(USERS_FILE, new UserAccount(name, passwords.hash(password, salt), salt,
                LocalDate.now(RamadanService.TIME_ZONE).toString()));
    }

    /** Returns a new session token if the credentials are correct. */
    public String login(String username, String password) throws AuthException, IOException {
        String name = clean(username);
        Instant now = clock.instant();
        Instant lock = lockedUntil.get(name);
        if (lock != null && now.isBefore(lock)) {
            long minutes = Math.max(1, Duration.between(now, lock).toMinutes() + 1);
            throw new AuthException("Too many wrong attempts. Try again in " + minutes + " minute" + (minutes == 1 ? "" : "s") + ".");
        }
        Optional<String[]> row = store.findByKey(USERS_FILE, name);
        if (row.isEmpty() || password == null || !passwords.verify(password, row.get()[2], row.get()[1])) {
            int failures = failedLogins.computeIfAbsent(name, k -> new int[1])[0] += 1;
            if (failures >= MAX_FAILED_LOGINS) {
                lockedUntil.put(name, now.plus(LOCK_TIME));
                failedLogins.remove(name);
            }
            throw new AuthException("Invalid username or password.");
        }
        failedLogins.remove(name);
        lockedUntil.remove(name);
        byte[] bytes = new byte[24];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        sessions.put(token, new Session(row.get()[0], now.plus(SESSION_LIFETIME)));
        removeExpiredSessions(now);
        return token;
    }

    public void logout(String token) {
        if (token != null) sessions.remove(token);
    }

    /** Returns the logged-in username for a token, or null if not logged in. */
    public String getUsername(String token) {
        if (token == null) return null;
        Session session = sessions.get(token);
        if (session == null) return null;
        if (!clock.instant().isBefore(session.expiresAt())) {
            sessions.remove(token);
            return null;
        }
        return session.username();
    }

    private void removeExpiredSessions(Instant now) {
        sessions.values().removeIf(session -> !now.isBefore(session.expiresAt()));
    }

    private String clean(String username) {
        return username == null ? "" : username.trim().toLowerCase();
    }
}
