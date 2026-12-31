package io.printfarm.clients;

import java.util.UUID;

public interface Warehouse {

    /** The same attempt must never reserve capacity twice. */
    boolean reserve(UUID attemptId,
                    String spoolId,
                    int grams);

    /** Commit actual usage and return the rest. Zero cancels the entire reservation. */
    void settle(UUID attemptId, int usedGrams);
}
