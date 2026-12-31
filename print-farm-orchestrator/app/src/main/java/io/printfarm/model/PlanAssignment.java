package io.printfarm.model;

import java.time.Instant;
import java.util.UUID;

public record PlanAssignment(UUID orderId,
                             Printer printer,
                             PrintProfile profile,
                             Instant start,
                             Instant end,
                             long lateMinutes) {
}
