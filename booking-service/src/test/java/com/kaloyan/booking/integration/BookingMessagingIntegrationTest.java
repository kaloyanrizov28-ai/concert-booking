package com.kaloyan.booking.integration;

import com.kaloyan.booking.booking.BookingService;
import com.kaloyan.booking.booking.BookingStatus;
import com.kaloyan.booking.booking.dto.CreateBookingRequest;
import com.kaloyan.booking.inbox.ProcessedEvent;
import com.kaloyan.booking.inventory.SeatStatus;
import com.kaloyan.events.Topics;
import com.kaloyan.events.booking.BookingConfirmed;
import com.kaloyan.events.booking.BookingRequested;
import com.kaloyan.events.payment.PaymentFailed;
import com.kaloyan.events.payment.PaymentSucceeded;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.header.Headers;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Delivery guarantees: duplicates, the transactional outbox, real records and poison pills. */
class BookingMessagingIntegrationTest extends AbstractKafkaIntegrationTest {

    private static final BigDecimal TOTAL = SEAT_PRICE.multiply(BigDecimal.TWO);
    private static final String TYPE_HEADER = "__TypeId__";

    @Autowired private BookingService bookingService;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private ProducerFactory<String, String> producerFactory;

    @Test
    void samePaymentSucceededTwice_confirmsOnce() throws Exception {
        TestConcert concert = givenConcert();
        long bookingId = bookSeats(concert);
        PaymentSucceeded payment = PaymentSucceeded.of(bookingId, TOTAL, "PAY-1");
        // Same key, so same partition: once this one is handled, both copies before it were too.
        PaymentFailed marker = PaymentFailed.of(bookingId, "marker");

        publish(Topics.PAYMENT_EVENTS, bookingId, payment);
        publish(Topics.PAYMENT_EVENTS, bookingId, payment);
        publish(Topics.PAYMENT_EVENTS, bookingId, marker);

        eventually().untilAsserted(() ->
                assertThat(processedEventRepository.existsById(marker.eventId())).isTrue());
        assertBooking(bookingId, BookingStatus.CONFIRMED);
        assertSeats(concert, SeatStatus.SOLD);
        assertThat(outboxEvents(bookingId, BookingConfirmed.class)).hasSize(1);
        assertThat(processedEventRepository.findAll())
                .extracting(ProcessedEvent::getEventId).containsOnlyOnce(payment.eventID());
    }

    @Test
    void seatAlreadyTaken_returns409AndWritesNothing() throws Exception {
        TestConcert concert = givenConcert();
        long winnerId = bookSeats(concert);

        postBooking(concert, "late@example.com").andExpect(status().isConflict());

        assertOnlyBooking(concert, winnerId);
    }

    /**
     * The loser here only fails at commit, after its outbox row was already inserted.
     * The row must disappear with the rest of the transaction.
     */
    @Test
    void seatTakenByConcurrentBooking_rollsBackTheOutboxRow() {
        TestConcert concert = givenConcert();
        TransactionTemplate loser = new TransactionTemplate(transactionManager);
        TransactionTemplate winner = new TransactionTemplate(transactionManager);
        winner.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        long[] winnerId = new long[1];

        assertThatThrownBy(() -> loser.executeWithoutResult(tx -> {
            bookingService.createBooking(request(concert, "loser@example.com"));
            winnerId[0] = winner.execute(inner ->
                    bookingService.createBooking(request(concert, "winner@example.com")).id());
        })).isInstanceOf(OptimisticLockingFailureException.class);

        assertOnlyBooking(concert, winnerId[0]);
    }

    @Test
    void confirmedBooking_arrivesOnBookingEventsTopic() throws Exception {
        TestConcert concert = givenConcert();
        long bookingId = bookSeats(concert);

        try (KeyedTopicConsumer consumer = consumer(Topics.BOOKING_EVENTS, bookingId)) {
            publish(Topics.PAYMENT_EVENTS, bookingId, PaymentSucceeded.of(bookingId, TOTAL, "PAY-1"));

            eventually().pollInSameThread().untilAsserted(() ->
                    assertThat(consumer.poll()).extracting(record -> header(record, TYPE_HEADER))
                            .containsExactly(BookingRequested.class.getName(), BookingConfirmed.class.getName()));

            ConsumerRecord<String, String> record = consumer.poll().getLast();
            assertThat(record.key()).isEqualTo(String.valueOf(bookingId));
            BookingConfirmed event = jsonMapper.readValue(record.value(), BookingConfirmed.class);
            assertThat(event.eventId()).isNotNull();
            assertThat(event.bookingId()).isEqualTo(bookingId);
            assertThat(event.concertId()).isEqualTo(concert.concertId());
            assertThat(event.seatIds()).containsExactlyInAnyOrderElementsOf(concert.seatIds());
            assertThat(event.customerEmail()).isEqualTo("fan@example.com");
            assertThat(event.amount()).isEqualByComparingTo(TOTAL);
        }
    }

    @Test
    void poisonPill_goesToDeadLetterTopicAndDoesNotBlockTheNextEvent() throws Exception {
        TestConcert concert = givenConcert();
        long bookingId = bookSeats(concert);
        String poison = "not json " + UUID.randomUUID();

        // Same key, so the valid event is right behind the poison pill in the same partition.
        publishRaw(Topics.PAYMENT_EVENTS, bookingId, poison, PaymentSucceeded.class);
        publish(Topics.PAYMENT_EVENTS, bookingId, PaymentSucceeded.of(bookingId, TOTAL, "PAY-1"));

        eventually().untilAsserted(() -> assertBooking(bookingId, BookingStatus.CONFIRMED));
        try (KeyedTopicConsumer consumer = consumer(Topics.PAYMENT_EVENTS + ".DLT", bookingId)) {
            eventually().pollInSameThread().untilAsserted(() ->
                    assertThat(consumer.poll()).singleElement().satisfies(record -> {
                        assertThat(record.value()).isEqualTo(poison);
                        assertThat(header(record, KafkaHeaders.DLT_ORIGINAL_TOPIC)).isEqualTo(Topics.PAYMENT_EVENTS);
                    }));
        }
    }

    private static CreateBookingRequest request(TestConcert concert, String email) {
        return new CreateBookingRequest(concert.concertId(), Set.copyOf(concert.seatIds()), email);
    }

    private void assertOnlyBooking(TestConcert concert, long bookingId) {
        assertThat(bookingRepository.findAll())
                .filteredOn(booking -> booking.getConcertId() == concert.concertId())
                .singleElement().satisfies(booking -> assertThat(booking.getId()).isEqualTo(bookingId));
        // Searched by concert, because the id of the rolled back booking is unknown.
        List<BookingRequested> requested = outboxRepository.findAll().stream()
                .filter(row -> row.getEvent_type().equals(BookingRequested.class.getName()))
                .map(row -> jsonMapper.readValue(row.getPayload(), BookingRequested.class))
                .filter(event -> event.concertId() == concert.concertId())
                .toList();
        assertThat(requested).singleElement()
                .satisfies(event -> assertThat(event.bookingId()).isEqualTo(bookingId));
    }

    private KeyedTopicConsumer consumer(String topic, long key) {
        return new KeyedTopicConsumer(kafka.getBootstrapServers(), topic, String.valueOf(key));
    }

    private void publishRaw(String topic, long key, String value, Class<?> claimedType) throws Exception {
        ProducerRecord<String, String> record = new ProducerRecord<>(topic, String.valueOf(key), value);
        record.headers().add(TYPE_HEADER, claimedType.getName().getBytes(StandardCharsets.UTF_8));
        KafkaTemplate<String, String> rawTemplate = new KafkaTemplate<>(producerFactory,
                Map.of(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class));
        try {
            rawTemplate.send(record).get(10, TimeUnit.SECONDS);
        } finally {
            rawTemplate.destroy();
        }
    }

    private static String header(ConsumerRecord<?, ?> record, String name) {
        Headers headers = record.headers();
        return new String(headers.lastHeader(name).value(), StandardCharsets.UTF_8);
    }
}
