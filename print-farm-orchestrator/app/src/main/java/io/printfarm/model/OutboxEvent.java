package io.printfarm.model;

import io.printfarm.model.enums.OutboxState;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "outbox_event")
public class OutboxEvent {

    @Id
    private UUID id;

    private UUID aggregateId;
    private String destination;
    private String eventType;
    private String payload;
    private String idempotencyKey;
    private Integer httpStatus;
    private int attemptCount;
    private int replayCount;
    private String lastError;
    private Instant createdAt;
    private Instant nextAttemptAt;
    private Instant sentAt;

    @Enumerated(EnumType.STRING)
    private OutboxState deliveryState;
}
