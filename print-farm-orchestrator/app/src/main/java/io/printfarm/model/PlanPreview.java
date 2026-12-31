package io.printfarm.model;

import java.time.Instant;

public record PlanPreview(long revision,
                          Instant anchor,
                          String algorithm,
                          PlanResult result) {
}
