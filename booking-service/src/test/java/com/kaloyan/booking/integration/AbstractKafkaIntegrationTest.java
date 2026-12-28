package com.kaloyan.booking.integration;

import com.kaloyan.booking.booking.Booking;
import com.kaloyan.booking.booking.BookingRepository;
import com.kaloyan.booking.booking.BookingStatus;
import com.kaloyan.booking.inbox.ProcessedEventRepository;
import com.kaloyan.booking.inventory.SeatInventory;
import com.kaloyan.booking.inventory.SeatInventoryRepository;
import com.kaloyan.booking.inventory.SeatStatus;
import com.kaloyan.booking.outbox.OutboxEventRepository;
import com.kaloyan.events.Topics;
import com.kaloyan.events.catalog.ConcertCreated;
import com.kaloyan.events.catalog.SeatInfo;
import org.awaitility.Awaitility;
import org.awaitility.core.ConditionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.kafka.KafkaContainer;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Runs booking-service against real PostgreSQL and Kafka; the tests play the other services.
 * Data is never cleaned up: every test creates its own concert and looks only at that.
 * Subclasses must not add properties or mocks, so that they all share one application context.
 */
@SpringBootTest(properties = {
        // Payment events must arrive within the hold, so it leaves room for a slow machine.
        "booking.hold-duration=5s",
        "booking.expiry-interval=PT0.5S",
        "booking.outbox.poll-publishing-interval=PT0.2S",
        "spring.kafka.consumer.auto-offset-reset=earliest",
        "spring.jpa.show-sql=false"
})
@AutoConfigureMockMvc
@Import(KafkaTestcontainersConfiguration.class)
abstract class AbstractKafkaIntegrationTest {

    static final BigDecimal SEAT_PRICE = new BigDecimal("49.99");

    private static final AtomicLong IDS = new AtomicLong(1_000_000);

    @Autowired KafkaTemplate<String, Object> kafkaTemplate;
    @Autowired KafkaContainer kafka;
    @Autowired MockMvc mockMvc;
    @Autowired JsonMapper jsonMapper;
    @Autowired BookingRepository bookingRepository;
    @Autowired SeatInventoryRepository seatRepository;
    @Autowired OutboxEventRepository outboxRepository;
    @Autowired ProcessedEventRepository processedEventRepository;
    @Autowired private KafkaListenerEndpointRegistry listenerRegistry;

    record TestConcert(long concertId, List<Long> seatIds) {
    }

    /** Otherwise the first test's hold could run out while the consumer group is still forming. */
    @BeforeEach
    void waitUntilListenersAreReady() {
        eventually().untilAsserted(() -> assertThat(listenerRegistry.getAllListenerContainers())
                .isNotEmpty()
                .allSatisfy(container -> assertThat(container.getAssignedPartitions()).hasSize(3)));
    }

    static ConditionFactory eventually() {
        return Awaitility.await().atMost(Duration.ofSeconds(20)).pollInterval(Duration.ofMillis(100));
    }

    static long uniqueId() {
        return IDS.incrementAndGet();
    }

    /** Sends like the other services do: same template, serializer and type headers. */
    void publish(String topic, long key, Object event) {
        try {
            kafkaTemplate.send(topic, String.valueOf(key), event).get(10, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new AssertionError("Could not publish " + event, e);
        }
    }

    /** Announces a new concert with two seats and waits until they can be booked. */
    TestConcert givenConcert() {
        TestConcert concert = new TestConcert(uniqueId(), List.of(uniqueId(), uniqueId()));
        List<SeatInfo> seats = List.of(
                new SeatInfo(concert.seatIds().get(0), 1, 1, SEAT_PRICE),
                new SeatInfo(concert.seatIds().get(1), 1, 2, SEAT_PRICE));
        publish(Topics.CATALOG_EVENTS, concert.concertId(), ConcertCreated.of(
                concert.concertId(), "Concert", "Artist", LocalDate.of(2030, 1, 1), 1L, seats));
        eventually().untilAsserted(() -> assertSeats(concert, SeatStatus.AVAILABLE));
        return concert;
    }

    ResultActions postBooking(TestConcert concert, String email) throws Exception {
        return mockMvc.perform(post("/booking")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"ConcertId": %d, "seatIds": %s, "customerEmail": "%s"}
                        """.formatted(concert.concertId(), concert.seatIds(), email)));
    }

    /** Books both seats through the REST endpoint and returns the booking id. */
    long bookSeats(TestConcert concert) throws Exception {
        String body = postBooking(concert, "fan@example.com")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn().getResponse().getContentAsString();
        return jsonMapper.readTree(body).get("id").asLong();
    }

    void awaitExpiry(long bookingId) {
        eventually().untilAsserted(() -> assertBooking(bookingId, BookingStatus.EXPIRED));
    }

    void assertBooking(long bookingId, BookingStatus expected) {
        assertThat(bookingRepository.findById(bookingId))
                .map(Booking::getBookingStatus)
                .contains(expected);
    }

    void assertSeats(TestConcert concert, SeatStatus expected) {
        assertThat(seatRepository.findAllById(concert.seatIds()))
                .hasSize(concert.seatIds().size())
                .allSatisfy(seat -> {
                    assertThat(seat.getConcertId()).isEqualTo(concert.concertId());
                    assertThat(seat.getStatus()).isEqualTo(expected);
                });
    }

    void assertSeatsReleased(TestConcert concert) {
        assertSeats(concert, SeatStatus.AVAILABLE);
        assertThat(seatRepository.findAllById(concert.seatIds()))
                .extracting(SeatInventory::getBookingId).containsOnlyNulls();
    }

    /** The booking's outbox events of one type, read back from their JSON payload. */
    <T> List<T> outboxEvents(long bookingId, Class<T> type) {
        return outboxRepository.findAll().stream()
                .filter(row -> row.getBookingId() == bookingId)
                .filter(row -> row.getTopic().equals(Topics.BOOKING_EVENTS))
                .filter(row -> row.getEvent_type().equals(type.getName()))
                .map(row -> jsonMapper.readValue(row.getPayload(), type))
                .toList();
    }
}
