package io.printfarm.service;

import io.printfarm.repository.OutboxEventRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.partners.enabled", havingValue = "true")
public class PartnerOutboxWorkerService {

    private final OutboxEventRepository events;
    private final OutboxDeliveryService delivery;
    private final RequestReplayService partners;

    @Scheduled(fixedDelayString = "${app.outbox.poll-ms:2000}")
    public void deliver() {
        delivery.drain(events::claimPartner,
                event -> partners.replay(event.getDestination(), event.getEventType(), event.getPayload()));
    }
}
