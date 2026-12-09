package com.healthsync.ai.service;

import com.healthsync.ai.model.UserProfile;
import com.healthsync.ai.storage.TextFileStore;

import java.io.IOException;
import java.util.Optional;

/** Reads and saves each user's profile (profiles.txt). */
public class ProfileService {
    private static final String FILE = "profiles.txt";
    private final TextFileStore store;

    public ProfileService(TextFileStore store) {
        this.store = store;
    }

    /** Empty if the user has not filled in their profile yet. */
    public Optional<UserProfile> find(String username) throws IOException {
        Optional<String[]> row = store.findByKey(FILE, username);
        return row.isPresent() ? Optional.of(UserProfile.fromFields(row.get())) : Optional.empty();
    }

    public synchronized void save(UserProfile profile) throws IOException {
        if (!store.update(FILE, profile)) store.append(FILE, profile);
    }
}
