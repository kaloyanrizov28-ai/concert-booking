package com.kaloyan.booking.booking;

import com.kaloyan.booking.booking.dto.BookingResponse;
import com.kaloyan.booking.booking.dto.CreateBookingRequest;
import com.kaloyan.booking.inbox.ProcessedEventRepository;
import com.kaloyan.booking.inventory.SeatInventory;
import com.kaloyan.booking.inventory.SeatInventoryRepository;
import com.kaloyan.booking.inventory.SeatStatus;
import com.kaloyan.booking.outbox.OutboxEventRepository;
import com.kaloyan.events.booking.BookingCanceled;
import com.kaloyan.events.booking.BookingConfirmed;
import com.kaloyan.events.payment.PaymentFailed;
import com.kaloyan.events.payment.PaymentSucceeded;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/** Kafka may deliver the same payment event more than once; its effects must happen only once. */
@SpringBootTest(properties = {
        "spring.kafka.listener.auto-startup=false",
        "spring.kafka.admin.auto-create=false",
        // keep the scheduled jobs out of the way
        "booking.expiry-interval=1h",
        "booking.outbox.poll-publishing-interval=1h"
})
@Import(TestcontainersConfiguration.class)
class PaymentIdempotencyIntegrationTest {

    private static final long CONCERT_ID = 1L;
    private static final long SEAT_ID = 42L;
    private static final BigDecimal PRICE = new BigDecimal("49.99");

    @MockitoBean private KafkaTemplate<String, Object> kafkaTemplate;

    @Autowired private PaymentEventsListener listener;
    @Autowired private BookingService bookingService;
    @Autowired private BookingRepository bookingRepository;
    @Autowired private SeatInventoryRepository seatRepository;
    @Autowired private OutboxEventRepository outboxRepository;
    @Autowired private ProcessedEventRepository processedEventRepository;
    @Autowired private TransactionTemplate transactionTemplate;

    @BeforeEach
    void setUp() {
        seatRepository.deleteAll();
        bookingRepository.deleteAll();
        outboxRepository.deleteAll();
        processedEventRepository.deleteAll();
        seatRepository.save(SeatInventory.available(SEAT_ID, CONCERT_ID, 1, 1, PRICE));
    }

    private BookingResponse holdSeat() {
        return bookingService.createBooking(
                new CreateBookingRequest(CONCERT_ID, Set.of(SEAT_ID), "fan@example.com"));
    }

    private BookingResponse expiredBooking() {
        BookingResponse booking = holdSeat();
        bookingService.expireBooking(booking.id(), booking.holdExpiresAt().plusSeconds(1));
        return booking;
    }

    private long outboxCount(Class<?> eventType) {
        return outboxRepository.findAll().stream()
                .filter(row -> row.getEvent_type().equals(eventType.getName()))
                .count();
    }

    @Test
    void duplicatePaymentSucceeded_confirmsOnce() {
        PaymentSucceeded event = PaymentSucceeded.of(holdSeat().id(), PRICE, "PAY-1");

        listener.handlePaymentSucceeded(event);
        listener.handlePaymentSucceeded(event);

        assertThat(outboxCount(BookingConfirmed.class)).isEqualTo(1);
        assertThat(processedEventRepository.count()).isEqualTo(1);
    }

    @Test
    void duplicatePaymentFailed_cancelsOnce() {
        PaymentFailed event = PaymentFailed.of(holdSeat().id(), "Card declined");

        listener.handlePaymentFailed(event);
        listener.handlePaymentFailed(event);

        assertThat(outboxCount(BookingCanceled.class)).isEqualTo(1);
        assertThat(processedEventRepository.count()).isEqualTo(1);
    }

    // The booking stays EXPIRED here, so its status alone does not stop a duplicate.
    @Test
    void duplicatePaymentAfterExpiry_publishesOneCancellation() {
        PaymentSucceeded event = PaymentSucceeded.of(expiredBooking().id(), PRICE, "PAY-1");

        listener.handlePaymentSucceeded(event);
        listener.handlePaymentSucceeded(event);

        assertThat(outboxCount(BookingCanceled.class)).isEqualTo(1);
    }

    @Test
    void sameEventHandledConcurrently_takesEffectOnce() throws Exception {
        int threads = 8;
        PaymentSucceeded event = PaymentSucceeded.of(expiredBooking().id(), PRICE, "PAY-1");
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> results = new ArrayList<>();

        try (ExecutorService executor = Executors.newFixedThreadPool(threads)) {
            for (int i = 0; i < threads; i++) {
                results.add(executor.submit(() -> {
                    start.await();
                    listener.handlePaymentSucceeded(event);
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> result : results) {
                result.get(30, TimeUnit.SECONDS);
            }
        }

        assertThat(outboxCount(BookingCanceled.class)).isEqualTo(1);
        assertThat(processedEventRepository.count()).isEqualTo(1);
    }

    @Test
    void rolledBackHandling_leavesNoMarkerSoRedeliveryIsProcessed() {
        BookingResponse booking = holdSeat();
        PaymentSucceeded event = PaymentSucceeded.of(booking.id(), PRICE, "PAY-1");

        transactionTemplate.executeWithoutResult(tx -> {
            listener.handlePaymentSucceeded(event);
            tx.setRollbackOnly();
        });
        assertThat(processedEventRepository.count()).isZero();

        listener.handlePaymentSucceeded(event);

        assertThat(bookingRepository.findById(booking.id()).orElseThrow().getBookingStatus())
                .isEqualTo(BookingStatus.CONFIRMED);
        assertThat(seatRepository.findById(SEAT_ID).orElseThrow().getStatus()).isEqualTo(SeatStatus.SOLD);
        assertThat(processedEventRepository.count()).isEqualTo(1);
    }
}
