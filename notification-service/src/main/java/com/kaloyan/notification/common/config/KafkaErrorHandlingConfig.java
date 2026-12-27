package com.kaloyan.notification.common.config;

import com.kaloyan.events.Topics;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.listener.RetryListener;
import org.springframework.kafka.support.ExponentialBackOffWithMaxRetries;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Failed records are retried with a growing delay and then moved to "&lt;topic&gt;.DLT",
 * so one bad record cannot block its partition.
 */
@Configuration
public class KafkaErrorHandlingConfig {
    private static final Logger log = LoggerFactory.getLogger(KafkaErrorHandlingConfig.class);

    private static final String DLT_SUFFIX = ".DLT";

    // Same partition count as the original topics, because the recoverer keeps the partition number.
    @Bean
    public KafkaAdmin.NewTopics deadLetterTopics() {
        return new KafkaAdmin.NewTopics(
                deadLetterTopic(Topics.CATALOG_EVENTS),
                deadLetterTopic(Topics.BOOKING_EVENTS)
        );
    }

    private static NewTopic deadLetterTopic(String topic) {
        return TopicBuilder.name(topic + DLT_SUFFIX).partitions(3).replicas(1).build();
    }

    /**
     * Sends poison pills unchanged, as raw bytes.
     * defaultCandidate = false: otherwise Spring Boot would not create its own JSON KafkaTemplate.
     */
    @Bean(defaultCandidate = false)
    public KafkaTemplate<String, byte[]> deadLetterBytesTemplate(ProducerFactory<String, byte[]> producerFactory) {
        return new KafkaTemplate<>(producerFactory,
                Map.of(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, ByteArraySerializer.class));
    }

    /** Spring Boot sets this bean on the auto-configured listener container factory. */
    @Bean
    public DefaultErrorHandler kafkaErrorHandler(
            KafkaTemplate<String, Object> kafkaTemplate,
            @Qualifier("deadLetterBytesTemplate") KafkaTemplate<String, byte[]> deadLetterBytesTemplate) {

        // The first type that matches the value wins, so byte[] must come before Object.
        Map<Class<?>, KafkaOperations<?, ?>> templates = new LinkedHashMap<>();
        templates.put(byte[].class, deadLetterBytesTemplate);
        templates.put(Object.class, kafkaTemplate);

        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(templates,
                (record, exception) -> new TopicPartition(record.topic() + DLT_SUFFIX, record.partition()));

        // First delivery + 3 retries, after 1s, 2s and 4s.
        ExponentialBackOffWithMaxRetries backOff = new ExponentialBackOffWithMaxRetries(3);
        backOff.setInitialInterval(1_000L);
        backOff.setMultiplier(2.0);
        backOff.setMaxInterval(10_000L);

        DefaultErrorHandler errorHandler = new DefaultErrorHandler(recoverer, backOff);
        // Retrying cannot fix these. Deserialization errors are already non-retryable by default.
        errorHandler.addNotRetryableExceptions(IllegalStateException.class, IllegalArgumentException.class);
        errorHandler.setRetryListeners(new LoggingRetryListener());
        return errorHandler;
    }

    private static class LoggingRetryListener implements RetryListener {
        @Override
        public void failedDelivery(ConsumerRecord<?, ?> record, Exception ex, int deliveryAttempt) {
            log.warn("Delivery attempt {} failed: topic={}, partition={}, offset={}, error={}",
                    deliveryAttempt, record.topic(), record.partition(), record.offset(), rootMessage(ex));
        }

        @Override
        public void recovered(ConsumerRecord<?, ?> record, Exception ex) {
            log.error("Record moved to {}{}: topic={}, partition={}, offset={}, error={}",
                    record.topic(), DLT_SUFFIX, record.topic(), record.partition(), record.offset(), rootMessage(ex));
        }

        @Override
        public void recoveryFailed(ConsumerRecord<?, ?> record, Exception original, Exception failure) {
            log.error("Could not move record to {}{}, it will be redelivered: topic={}, partition={}, offset={}, error={}",
                    record.topic(), DLT_SUFFIX, record.topic(), record.partition(), record.offset(), rootMessage(failure));
        }

        // The outer exception only says that the listener failed; the root cause says why.
        private static String rootMessage(Exception ex) {
            return NestedExceptionUtils.getMostSpecificCause(ex).toString();
        }
    }
}
