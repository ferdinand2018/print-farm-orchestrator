package io.printfarm.message;

import io.printfarm.repository.OutboxEventRepository;
import io.printfarm.service.OutboxDeliveryService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

import static io.printfarm.constants.FarmConstants.ORDER_TOPIC;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.events.enabled", havingValue = "true")
public class OrderEventProducer {

    private final OutboxEventRepository events;
    private final KafkaTemplate<Object, Object> kafka;
    private final OutboxDeliveryService delivery;

    @Value(ORDER_TOPIC)
    private String topic;

    @Scheduled(fixedDelayString = "${app.events.delay-ms:1000}")
    public void publish() {
        delivery.drain(events::claimNext, event -> kafka.send(topic,
                event.getAggregateId().toString(), event.getPayload()).get(5, TimeUnit.SECONDS));
    }
}
