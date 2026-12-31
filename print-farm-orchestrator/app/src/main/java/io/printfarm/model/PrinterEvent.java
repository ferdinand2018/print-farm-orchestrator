package io.printfarm.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.printfarm.model.enums.PrinterEventKind;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

public record PrinterEvent(@Min(1) @Max(1) int version,

                           @NotBlank @Size(max = 80) String source,

                           @NotNull UUID eventId,

                           @NotBlank @Size(max = 80) String printerId,

                           UUID attemptId,

                           @JsonProperty(required = true) @Min(0) long sequence,

                           @NotNull Instant recordedAt,

                           @NotNull PrinterEventKind kind,

                           @Min(0) @Max(100) Integer progress,

                           Double nozzleC,
                           Double bedC) {
}
