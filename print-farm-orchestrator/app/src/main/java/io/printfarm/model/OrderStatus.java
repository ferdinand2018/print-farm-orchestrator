package io.printfarm.model;

import java.time.Instant;
import java.util.UUID;

public record OrderStatus(UUID id,
                          String state,
                          int accepted,
                          int remaining,
                          Instant forecast) {
}
