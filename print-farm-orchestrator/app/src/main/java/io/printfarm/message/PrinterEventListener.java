package io.printfarm.message;

import io.printfarm.service.FeatureFlagsService;
import lombok.RequiredArgsConstructor;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.listener.BatchListenerFailedException;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

import static io.printfarm.constants.FarmConstants.EXECUTOR_TELEMETRY;
import static io.printfarm.constants.FarmConstants.PRINTER_LISTENER;
import static io.printfarm.constants.FarmConstants.TELEMETRY_FACTORY;
import static io.printfarm.constants.FarmConstants.TELEMETRY_GROUP;
import static io.printfarm.constants.FarmConstants.TOPIC_EVENTS;
import static io.printfarm.constants.FarmConstants.TOPIC_TELEMETRY;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.telemetry.enabled", havingValue = "true")
public class PrinterEventListener {

    private final QueueConsumer<String, String> consumer;
    private final FeatureFlagsService flags;

    @Qualifier(EXECUTOR_TELEMETRY)
    private final Executor workers;

    @KafkaListener(id = PRINTER_LISTENER, containerFactory = TELEMETRY_FACTORY,
            groupId = TELEMETRY_GROUP, topics = {TOPIC_EVENTS, TOPIC_TELEMETRY})
    public void consume(List<ConsumerRecord<String, String>> records) {
        int batchSize = flags.batchSize();
        for (int start = 0; start < records.size(); start += batchSize) {
            int end = Math.min(start + batchSize, records.size());
            processBatch(records, groupByPrinter(records, start, end));
        }
    }

    private Collection<List<Integer>> groupByPrinter(List<ConsumerRecord<String, String>> records,
                                                     int start,
                                                     int end) {
        Map<String, List<Integer>> positions = new LinkedHashMap<>();
        for (int i = start; i < end; i++) {
            positions.computeIfAbsent(records.get(i).key(), ignored -> new ArrayList<>()).add(i);
        }
        return positions.values();
    }

    private void processBatch(List<ConsumerRecord<String, String>> records, Collection<List<Integer>> groups) {
        var tasks = groups.stream()
                .map(indexes -> CompletableFuture.supplyAsync(() -> processPrinter(records, indexes), workers))
                .toList();

        // Commit only the prefix before the earliest failure, regardless of completion order.
        var failure = tasks.stream().map(CompletableFuture::join)
                .flatMap(Optional::stream)
                .min(Comparator.comparingInt(BatchListenerFailedException::getIndex));
        if (failure.isPresent()) {
            throw failure.get();
        }
    }

    private Optional<BatchListenerFailedException> processPrinter(List<ConsumerRecord<String, String>> records,
                                                                  List<Integer> indexes) {
        for (int index : indexes) {
            try {
                consumer.processMessage(records.get(index));
            } catch (RuntimeException ex) {
                return Optional.of(new BatchListenerFailedException("Printer event failed", ex, index));
            }
        }
        return Optional.empty();
    }
}
