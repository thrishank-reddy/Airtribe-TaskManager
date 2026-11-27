package service;

import api.ApiResponse;
import exception.ConflictException;
import java.util.HashMap;
import java.util.Map;

/** Singleton. Maps an idempotency key to the fingerprint of the request and the stored response. */
public final class IdempotencyStore {
    private static final IdempotencyStore INSTANCE = new IdempotencyStore();

    private final Map<String, Record> records = new HashMap<>();

    private IdempotencyStore() { }

    public static IdempotencyStore getInstance() { return INSTANCE; }

    /** null = key never seen. Same key + same request = stored response. Same key + different request = 422. */
    public synchronized ApiResponse lookup(String key, String fingerprint) {
        Record r = records.get(key);
        if (r == null) return null;
        if (!r.fingerprint.equals(fingerprint)) {
            throw new ConflictException("Idempotency key \"" + key + "\" was already used with a different request");
        }
        return r.response;
    }

    /** Callers store successful responses only. */
    public synchronized void store(String key, String fingerprint, ApiResponse response) {
        records.put(key, new Record(fingerprint, response));
    }

    public synchronized void clear() { records.clear(); }

    private static final class Record {
        final String fingerprint;
        final ApiResponse response;
        Record(String fingerprint, ApiResponse response) {
            this.fingerprint = fingerprint;
            this.response = response;
        }
    }
}
