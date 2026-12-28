package com.kaloyan.booking.integration;

import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Reads one topic from the beginning and keeps only the records with one key.
 * Values stay raw strings, so tests see exactly what was sent.
 * KafkaConsumer is not thread-safe: use it with await().pollInSameThread().
 */
class KeyedTopicConsumer implements AutoCloseable {

    private final KafkaConsumer<String, String> consumer;
    private final String key;
    private final List<ConsumerRecord<String, String>> matching = new ArrayList<>();

    KeyedTopicConsumer(String bootstrapServers, String topic, String key) {
        this.key = key;
        this.consumer = new KafkaConsumer<>(Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers,
                ConsumerConfig.GROUP_ID_CONFIG, "test-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false
        ), new StringDeserializer(), new StringDeserializer());
        consumer.subscribe(List.of(topic));
    }

    /** Polls once and returns every matching record received so far. */
    List<ConsumerRecord<String, String>> poll() {
        for (ConsumerRecord<String, String> record : consumer.poll(Duration.ofMillis(200))) {
            if (key.equals(record.key())) {
                matching.add(record);
            }
        }
        return List.copyOf(matching);
    }

    @Override
    public void close() {
        consumer.close();
    }
}
