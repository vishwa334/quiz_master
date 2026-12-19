package com.project.quizmasterbackend.storage;

import org.springframework.core.io.Resource;

import java.io.IOException;
import java.io.InputStream;
import java.util.Optional;

/** Where uploaded media bytes live. Local disk for development; an object-store implementation arrives in Phase 15. */
public interface StorageService {

    /** Stores the bytes under a key made by the caller (see {@link #isValidKey}). Never overwrites an existing key. */
    void save(String key, byte[] content) throws IOException;

    /**
     * Stores the bytes of a stream under the key without holding them all in memory (PDF notes can be 20 MB). Never overwrites an
     * existing key. The default reads everything; implementations that can stream (local disk, an object store) override it.
     */
    default void save(String key, InputStream content) throws IOException {
        save(key, content.readAllBytes());
    }

    /** Empty when the key is malformed or nothing is stored under it. */
    Optional<Resource> load(String key);

    /** Best effort removal (used to undo a save when the database insert fails). */
    void delete(String key);

    /** Keys are a lower-case UUID plus a known extension (images, PDF notes and report exports); nothing else can ever reach the file system. */
    static boolean isValidKey(String key) {
        return key != null && key.matches("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.(png|jpg|webp|pdf|csv|xlsx)$");
    }
}
