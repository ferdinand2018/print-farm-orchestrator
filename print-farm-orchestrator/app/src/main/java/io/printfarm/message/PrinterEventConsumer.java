package io.printfarm.message;

import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import io.printfarm.exception.ValidationException;
import io.printfarm.metrics.FarmMetrics;
import io.printfarm.model.PrinterEvent;
import io.printfarm.service.TelemetryService;
import io.printfarm.utils.JsonUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.MDC;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.support.micrometer.KafkaRecordReceiverContext;
import org.springframework.stereotype.Component;

import static io.printfarm.constants.FarmConstants.PRINTER_LISTENER;
import static io.printfarm.constants.LogFields.EVENT_ID;
import static io.printfarm.constants.MetricNames.TELEMETRY_PROCESSING;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.telemetry.enabled", havingValue = "true")
public class PrinterEventConsumer implements QueueConsumer<String, String> {

    private final TelemetryService service;
    private final FarmMetrics meters;
    private final ObservationRegistry observations;

    @Override
    public void processMessage(ConsumerRecord<String, String> record) {
        Observation.createNotStarted(TELEMETRY_PROCESSING,
                        () -> new KafkaRecordReceiverContext(record, PRINTER_LISTENER, () -> null), observations)
                .observe(() -> accept(record));
    }

    private void accept(ConsumerRecord<String, String> record) {
        try {
            PrinterEvent event = decode(record.value());
            validateKey(record.key(), event);
            try (var ignored = MDC.putCloseable(EVENT_ID, String.valueOf(event.eventId()))) {
                service.accept(event);
            }
        } catch (ValidationException failure) {
            log.atWarn().addKeyValue("topic", record.topic()).addKeyValue("offset", record.offset())
                    .addKeyValue("partition", record.partition()).addKeyValue("errorCode", failure.getErrorCode().getCode())
                    .log("Invalid printer event");
            throw failure;
        }
    }

    private void validateKey(String key, PrinterEvent event) {
        if (event == null || key == null || !key.equals(event.printerId())) {
            meters.rejected("key");
            throw new ValidationException("Kafka key must match printerId");
        }
    }

    private PrinterEvent decode(String json) {
        try {
            return JsonUtils.parseStrict(json, PrinterEvent.class);
        } catch (IllegalArgumentException failure) {
            meters.rejected("json");
            throw new ValidationException("Invalid printer event JSON");
        }
    }
}
