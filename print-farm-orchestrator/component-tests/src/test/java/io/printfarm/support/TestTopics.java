package io.printfarm.support;

import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.admin.OffsetSpec;
import org.apache.kafka.clients.admin.RecordsToDelete;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.errors.GroupIdNotFoundException;
import org.apache.kafka.common.errors.InvalidMetadataException;
import org.awaitility.core.ConditionFactory;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.apache.kafka.clients.admin.OffsetSpec.earliest;
import static org.apache.kafka.clients.admin.OffsetSpec.latest;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

record TestTopics(String namespace) {

    String orders() {
        return "farm.orders." + namespace;
    }

    String readings() {
        return "printer.telemetry." + namespace;
    }

    String events() {
        return "printer.events." + namespace;
    }

    String group() {
        return "component-" + namespace;
    }

    private List<String> names() {
        return List.of(orders(), readings(), events(), events() + ".DLT", readings() + ".DLT");
    }

    void create(Admin admin) throws ExecutionException, InterruptedException, TimeoutException {
        var topics = names().stream().map(name -> new NewTopic(name, 1, (short) 1)).toList();
        admin.createTopics(topics).all().get(30, TimeUnit.SECONDS);
    }

    void awaitEmpty(Admin admin) {
        // Kafka retains the next offset after deletion. Empty partitions may start above zero.
        assertThat(offsets(admin, earliest())).as("Kafka start offsets").isEqualTo(offsets(admin, latest()));
    }

    void awaitConsumption(Admin admin) {
        var targets = offsets(admin, latest());
        var inputs = List.of(readings(), events());
        targets.entrySet().removeIf(entry -> !inputs.contains(entry.getKey().topic()) || entry.getValue() == 0);
        if (targets.isEmpty()) {
            return;
        }
        // The listener commits the batch only after completing its asynchronous work.
        awaitKafka("Committed input offsets")
                .untilAsserted(() -> {
                    var committed = admin.listConsumerGroupOffsets(group())
                            .partitionsToOffsetAndMetadata().get(5, TimeUnit.SECONDS);
                    targets.forEach((partition, end) -> {
                        var position = committed.get(partition);
                        assertThat(position).as("Commit for %s", partition).isNotNull();
                        assertThat(position.offset()).as("Offset for %s", partition).isEqualTo(end);
                    });
                });
    }

    void clear(Admin admin) throws ExecutionException, InterruptedException, TimeoutException {
        var starts = offsets(admin, earliest());
        var deletions = new HashMap<TopicPartition, RecordsToDelete>();
        offsets(admin, latest()).forEach((partition, end) -> {
            if (starts.get(partition) < end) {
                deletions.put(partition, RecordsToDelete.beforeOffset(end));
            }
        });
        if (!deletions.isEmpty()) {
            admin.deleteRecords(deletions).all().get(30, TimeUnit.SECONDS);
            awaitEmpty(admin);
        }
    }

    private Map<TopicPartition, Long> offsets(Admin admin,
                                             OffsetSpec spec) {
        var partitions = new HashMap<TopicPartition, OffsetSpec>();
        names().forEach(name -> partitions.put(new TopicPartition(name, 0), spec));
        // Topic creation can complete before the broker sees the new partition leaders.
        var result = new HashMap<TopicPartition, Long>();
        awaitKafka("Partition metadata")
                .until(() -> admin.listOffsets(partitions).all().get(5, TimeUnit.SECONDS),
                        values -> values.keySet().equals(partitions.keySet()))
                .forEach((partition, info) -> result.put(partition, info.offset()));
        return result;
    }

    private ConditionFactory awaitKafka(String operation) {
        return await(operation + " for " + namespace)
                .atMost(Duration.ofSeconds(30))
                .pollDelay(Duration.ZERO)
                .pollInterval(Duration.ofMillis(150))
                .ignoreExceptionsMatching(error -> error instanceof ExecutionException
                        && (error.getCause() instanceof InvalidMetadataException
                        || error.getCause() instanceof GroupIdNotFoundException));
    }

    void remove(Admin admin) throws ExecutionException, InterruptedException, TimeoutException {
        admin.deleteTopics(names()).all().get(30, TimeUnit.SECONDS);
    }
}
