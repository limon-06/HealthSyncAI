package com.healthsync.ai.storage;

/**
 * Interface for any object that can be saved as one line in a .txt file.
 * Models implement it, so TextFileStore can save them without knowing their type (polymorphism).
 */
public interface Storable {
    /** Unique key (first column) used to find, update or delete the record. */
    String getKey();

    /** The values to write, in column order. */
    String[] toFields();
}
