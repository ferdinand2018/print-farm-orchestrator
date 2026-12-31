package io.printfarm.message;

import org.apache.kafka.clients.consumer.ConsumerRecord;

@FunctionalInterface
public interface QueueConsumer<K, V> {

    void processMessage(ConsumerRecord<K, V> record);
}
