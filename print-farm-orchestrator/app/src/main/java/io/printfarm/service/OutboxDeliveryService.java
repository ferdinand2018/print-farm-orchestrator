package io.printfarm.service;

import io.printfarm.exception.ApplicationException;
import io.printfarm.exception.ValidationException;
import io.printfarm.metrics.FarmMetrics;
import io.printfarm.model.OutboxEvent;
import io.printfarm.model.enums.OutboxState;
import io.printfarm.repository.OutboxEventRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import static io.printfarm.constants.FarmConstants.OUTBOX_KAFKA;

@Slf4j
@Service
@RequiredArgsConstructor
public class OutboxDeliveryService {

    private static final int MAX_BATCH_SIZE = 50;

    private final OutboxEventRepository events;
    private final TransactionTemplate tx;
    private final FarmMetrics metrics;

    @Value("${app.outbox.max-replays:6}")
    private int maxReplays;

    public void drain(Supplier<Optional<OutboxEvent>> claim, Delivery delivery) {
        for (int count = 0; count < MAX_BATCH_SIZE && !Thread.currentThread().isInterrupted(); count++) {
            UUID token = UUID.randomUUID();
            var event = leaseNext(claim, token);
            if (event == null) {
                return;
            }
            // Network I/O runs after commit. Only the current lease owner can complete the row.
            deliver(event, token, delivery);
        }
    }

    private OutboxEvent leaseNext(Supplier<Optional<OutboxEvent>> claim, UUID token) {
        return tx.execute(status -> claim.get().map(event -> {
            events.lease(event.getId(), token);
            return event;
        }).orElse(null));
    }

    private void deliver(OutboxEvent event,
                         UUID token,
                         Delivery delivery) {
        try {
            delivery.send(event);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return;
        } catch (Exception failure) {
            failed(event, token, failure);
            return;
        }
        if (events.acknowledge(event.getId(), token) == 1) {
            metrics.outbox(event.getDestination(), event.getEventType(), OutboxState.SENT.name());
        } else {
            log.warn("Lost lease for event {}", event.getId());
        }
    }

    private void failed(OutboxEvent event,
                        UUID token,
                        Exception failure) {
        String reason = failure instanceof ApplicationException app
                ? app.getErrorCode().name() : failure.getClass().getSimpleName();
        var state = OutboxState.PENDING;
        // Kafka keeps the lease until expiry to preserve order within the aggregate.
        if (!OUTBOX_KAFKA.equals(event.getDestination())) {
            state = replayState(event, failure);
            long wait = Math.min(900L, 10L << Math.min(7, event.getReplayCount()));
            if (events.defer(event.getId(), token, state.name(), reason, wait) == 0) {
                log.warn("Lost lease for event {}", event.getId());
                return;
            }
        }
        metrics.outbox(event.getDestination(), event.getEventType(), state.name());
        log.warn("Delivery of {} to {} failed, state={}, cause={}", event.getId(), event.getDestination(),
                state, reason);
    }

    private OutboxState replayState(OutboxEvent event, Exception failure) {
        boolean permanent = failure instanceof ValidationException
                || failure instanceof ApplicationException app && !app.isRetryable();
        return permanent || event.getReplayCount() + 1 >= maxReplays ? OutboxState.DEAD : OutboxState.PENDING;
    }

    @FunctionalInterface
    public interface Delivery {

        void send(OutboxEvent event) throws Exception;
    }
}
