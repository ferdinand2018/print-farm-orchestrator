package io.printfarm.message;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.header.Headers;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;

import java.util.Locale;
import java.util.Set;

import static io.printfarm.constants.FarmConstants.DLT_SUFFIX;

public final class DeadLetterProducer extends DeadLetterPublishingRecoverer {

    private static final Set<String> TRACE_HEADERS = Set.of("traceparent", "tracestate", "baggage",
        "b3", "traceid", "spanid", "trace-id", "span-id", "x-trace-id", "x-span-id", "uber-trace-id");

    public DeadLetterProducer(KafkaTemplate<Object, Object> template) {
        super(template, (record, error) -> new TopicPartition(record.topic() + DLT_SUFFIX, record.partition()));
        setFailIfSendResultIsError(true);
    }

    @Override
    protected ProducerRecord<Object, Object> createProducerRecord(ConsumerRecord<?, ?> record,
                                                                  TopicPartition destination,
                                                                  Headers headers,
                                                                  byte[] key,
                                                                  byte[] value) {
        // The recoverer copies source headers even when tracing propagation is switched off.
        for (var header : headers.toArray()) {
            String name = header.key().toLowerCase(Locale.ROOT);
            if (name.startsWith("x-b3-") || TRACE_HEADERS.contains(name)) {
                headers.remove(header.key());
            }
        }
        return super.createProducerRecord(record, destination, headers, key, value);
    }
}
