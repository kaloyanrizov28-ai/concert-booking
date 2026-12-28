package com.kaloyan.booking.integration;

import com.kaloyan.events.Topics;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaAdmin;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * PostgreSQL and Kafka for the integration tests. The containers are static, so every application
 * context in this module run gets the same two; Testcontainers removes them when the JVM exits.
 * Separate from TestcontainersConfiguration, whose tests need no broker and empty whole tables.
 */
@TestConfiguration(proxyBeanMethods = false)
public class KafkaTestcontainersConfiguration {

    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17");
    // Same version as docker-compose.yml.
    private static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.3.2");

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
        return POSTGRES;
    }

    @Bean
    @ServiceConnection
    KafkaContainer kafka() {
        return KAFKA;
    }

    /** Topics that catalog-service and payment-service create in production. */
    @Bean
    KafkaAdmin.NewTopics topicsOfOtherServices() {
        return new KafkaAdmin.NewTopics(topic(Topics.CATALOG_EVENTS), topic(Topics.PAYMENT_EVENTS));
    }

    private static NewTopic topic(String name) {
        return TopicBuilder.name(name).partitions(3).replicas(1).build();
    }
}
