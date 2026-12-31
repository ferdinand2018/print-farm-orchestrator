package io.printfarm.clients;

import java.util.UUID;

public interface Equipment {

    boolean available(String printerId, String material);

    /** An ambiguous response must be reconciled, never blindly retried. */
    void start(String printerId,
               String fileName,
               UUID attemptId);

    /** Name of the actively printing file, or null if no active print is known. */
    String currentFile(String printerId);
}
