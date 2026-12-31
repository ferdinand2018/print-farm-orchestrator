package io.printfarm.model;

import java.time.Instant;

public record OrderCommand(String source,
                           String externalId,
                           String model,
                           String material,
                           String color,
                           int quantity,
                           Instant dueAt,
                           boolean urgent) {
}
