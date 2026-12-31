package io.printfarm.model;

/** The allowlisted message body never includes transport headers, tokens or host credentials. */
public record PartnerRequest(String system,
                             String operation,
                             String payload,
                             String idempotencyKey,
                             boolean retrySafe,
                             boolean replayable) {
}
