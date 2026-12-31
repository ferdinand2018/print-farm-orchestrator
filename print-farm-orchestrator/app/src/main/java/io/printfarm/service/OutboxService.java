package io.printfarm.service;

import io.printfarm.metrics.FarmMetrics;
import io.printfarm.model.OutboxEvent;
import io.printfarm.model.PartnerRequest;
import io.printfarm.model.enums.OutboxState;
import io.printfarm.repository.OutboxEventRepository;
import io.printfarm.utils.JsonUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static io.printfarm.constants.FarmConstants.OUTBOX_KAFKA;

@Service
@RequiredArgsConstructor
public class OutboxService implements FailedRequestOutboxService {

    private final OutboxEventRepository events;
    private final FarmMetrics metrics;

    @Value("${app.outbox.initial-delay:30s}")
    private Duration delay;

    @Transactional(propagation = Propagation.MANDATORY)
    public void record(UUID id,
                       String kind,
                       Object details) {
        UUID eventId = UUID.randomUUID();
        Instant now = Instant.now();
        var envelope = new OrderEvent(eventId, id, kind, now, actor(), details);
        persist(OutboxEvent.builder()
                .id(eventId)
                .aggregateId(id)
                .payload(JsonUtils.serialiseToJson(envelope))
                .createdAt(now)
                .idempotencyKey(eventId.toString())
                .destination(OUTBOX_KAFKA)
                .eventType(kind)
                .deliveryState(OutboxState.PENDING)
                .build());
    }

    private String actor() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        return auth == null ? "system" : auth.getName();
    }

    // A rollback of the caller's business transaction must not discard a failed external request.
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void save(PartnerRequest request,
                     int status,
                     int attempts,
                     String errorCode) {
        UUID eventId = UUID.randomUUID();
        Instant now = Instant.now();
        persist(OutboxEvent.builder()
                .id(eventId)
                .aggregateId(eventId)
                .payload(request.payload())
                .createdAt(now)
                .idempotencyKey(request.idempotencyKey())
                .destination(request.system())
                .eventType(request.operation())
                .httpStatus(status > 0 ? status : null)
                .attemptCount(attempts)
                .lastError(errorCode)
                .nextAttemptAt(request.replayable() ? now.plus(delay) : null)
                .deliveryState(request.replayable() ? OutboxState.PENDING : OutboxState.REVIEW)
                .build());
    }

    private void persist(OutboxEvent event) {
        events.save(event);
        metrics.outbox(event.getDestination(), event.getEventType(), event.getDeliveryState().name());
    }

    private record OrderEvent(UUID eventId,
                              UUID orderId,
                              String type,
                              Instant at,
                              String actor,
                              Object details) {
    }
}
