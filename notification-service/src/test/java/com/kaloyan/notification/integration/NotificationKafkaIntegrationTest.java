package com.kaloyan.notification.integration;

import com.kaloyan.events.Topics;
import com.kaloyan.events.booking.BookingConfirmed;
import com.kaloyan.events.booking.BookingEvent;
import com.kaloyan.events.booking.BookingExpired;
import org.apache.kafka.clients.admin.NewTopic;
import org.awaitility.Awaitility;
import org.awaitility.core.ConditionFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.KafkaTemplate;
import org.testcontainers.kafka.KafkaContainer;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

/** Runs notification-service against real Kafka; the test plays booking-service. */
@SpringBootTest(properties = "spring.kafka.consumer.auto-offset-reset=earliest")
@ExtendWith(OutputCaptureExtension.class)
class NotificationKafkaIntegrationTest {

    private static final AtomicLong BOOKING_IDS = new AtomicLong(1_000_000);

    @TestConfiguration(proxyBeanMethods = false)
    static class Containers {

        // Static: one broker per module run, even if more contexts are added later.
        // Same version as docker-compose.yml.
        private static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.3.2");

        @Bean
        @ServiceConnection
        KafkaContainer kafka() {
            return KAFKA;
        }

        /** Created by booking-service and catalog-service in production. */
        @Bean
        KafkaAdmin.NewTopics topicsOfOtherServices() {
            return new KafkaAdmin.NewTopics(topic(Topics.BOOKING_EVENTS), topic(Topics.CATALOG_EVENTS));
        }

        private static NewTopic topic(String name) {
            return TopicBuilder.name(name).partitions(3).replicas(1).build();
        }
    }

    @Autowired private KafkaTemplate<String, Object> kafkaTemplate;

    private final long bookingId = BOOKING_IDS.incrementAndGet();
    private final BookingConfirmed confirmed = BookingConfirmed.of(
            bookingId, 7L, List.of(1L, 2L), "fan@example.com", new BigDecimal("99.98"));
    private final String confirmedMessage =
            "Booking confirmed: " + bookingId + ", seats: [1, 2], total: 99.98";

    private void publish(BookingEvent event) throws Exception {
        kafkaTemplate.send(Topics.BOOKING_EVENTS, String.valueOf(bookingId), event).get(10, TimeUnit.SECONDS);
    }

    private static ConditionFactory eventually() {
        return Awaitility.await().atMost(Duration.ofSeconds(20)).pollInterval(Duration.ofMillis(100));
    }

    @Test
    void bookingConfirmed_isLoggedWithoutErrors(CapturedOutput output) throws Exception {
        publish(confirmed);

        eventually().untilAsserted(() -> assertThat(output).contains(confirmedMessage));
        // Written by the error handler for every failed delivery.
        assertThat(output).doesNotContain("Delivery attempt").doesNotContain("Record moved to");
    }

    @Test
    void sameEventTwice_isLoggedOnce(CapturedOutput output) throws Exception {
        publish(confirmed);
        publish(confirmed);
        // Same key, so same partition: once this one is logged, both copies before it were handled.
        publish(BookingExpired.of(bookingId, 7L));

        eventually().untilAsserted(() -> assertThat(output).contains("Booking expired: " + bookingId));
        assertThat(output.getAll()).containsOnlyOnce(confirmedMessage);
    }
}
