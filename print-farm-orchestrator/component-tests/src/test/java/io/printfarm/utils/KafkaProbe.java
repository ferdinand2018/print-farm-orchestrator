package io.printfarm.utils;

import com.fasterxml.jackson.databind.JsonNode;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.header.Header;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

public final class KafkaProbe {

    private static final Duration TIMEOUT = Duration.ofSeconds(35);

    private final String bootstrap;

    public KafkaProbe(String bootstrap) {
        this.bootstrap = bootstrap;
    }

    public void publish(String topic,
                        String key,
                        String... payloads) throws Exception {
        Map<String, Object> config = Map.of(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrap);
        try (var producer = new KafkaProducer<>(config, new StringSerializer(), new StringSerializer())) {
            for (String body : payloads) {
                var message = new ProducerRecord<>(topic, key, body);
                // Even incoming messages with transport metadata must not leak it to the dead-letter queue.
                message.headers().add("traceparent",
                        "00-0123456789abcdef0123456789abcdef-1111111111111111-01".getBytes(StandardCharsets.UTF_8));
                producer.send(message).get(10, TimeUnit.SECONDS);
            }
        }
    }

    public JsonNode expectOrderEvent(String topic,
                                     UUID orderId,
                                     String kind) {
        var body = JsonUtils.parseJsonTree(read(topic, orderId.toString(), 1).getFirst());
        assertThat(body.path("orderId").asText()).isEqualTo(orderId.toString());
        assertThat(body.path("type").asText()).isEqualTo(kind);
        assertThat(body.path("eventId").asText()).isNotBlank();
        return body;
    }

    public List<String> read(String topic,
                             String key,
                             int count) {
        List<String> values = new ArrayList<>();
        Map<String, Object> config = Map.of(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrap,
                ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);
        try (var reader = new KafkaConsumer<>(config, new StringDeserializer(), new StringDeserializer())) {
            reader.assign(List.of(new TopicPartition(topic, 0)));
            reader.seekToBeginning(reader.assignment());
            long deadline = System.nanoTime() + TIMEOUT.toNanos();
            do {
                for (var record : reader.poll(Duration.ofMillis(250))) {
                    assertThat(record.key()).as("Unexpected Kafka key in %s", topic).isEqualTo(key);
                    var headers = Arrays.stream(record.headers().toArray()).map(Header::key).toList();
                    TestMatcher.noTrace(headers, record.value());
                    values.add(record.value());
                }
            } while (values.size() < count && System.nanoTime() < deadline);
        }
        assertThat(values).as("Messages in %s with key %s", topic, key).hasSize(count);
        return values;
    }
}
