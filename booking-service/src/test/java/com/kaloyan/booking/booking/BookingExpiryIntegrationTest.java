package com.kaloyan.booking.booking;

import com.kaloyan.booking.booking.dto.BookingResponse;
import com.kaloyan.booking.booking.dto.CreateBookingRequest;
import com.kaloyan.booking.inventory.SeatInventory;
import com.kaloyan.booking.inventory.SeatInventoryRepository;
import com.kaloyan.booking.inventory.SeatStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs expiry against a real Postgres: checks the derived repository query
 * and that the status change and seat release are actually persisted.
 */
@SpringBootTest(properties = {
        "spring.kafka.listener.auto-startup=false",
        "spring.kafka.admin.auto-create=false",
        "booking.hold-duration=5m",
        // keep the scheduled job out of the way; the test drives expiry itself
        "booking.expiry-interval=1h"
})
@Import(TestcontainersConfiguration.class)
class BookingExpiryIntegrationTest {

    private static final long CONCERT_ID = 1L;
    private static final long SEAT_ID = 42L;
    private static final Duration HOLD = Duration.ofMinutes(5);

    // No broker in tests: BookingEventPublisher sends to this mock instead of Kafka.
    @MockitoBean private KafkaTemplate<String, Object> kafkaTemplate;

    @Autowired private BookingService bookingService;
    @Autowired private BookingRepository bookingRepository;
    @Autowired private SeatInventoryRepository seatRepository;

    @BeforeEach
    void setUp() {
        seatRepository.deleteAll();
        bookingRepository.deleteAll();
        seatRepository.save(SeatInventory.available(SEAT_ID, CONCERT_ID, 1, 1, new BigDecimal("49.99")));
    }

    private BookingResponse holdSeat() {
        return bookingService.createBooking(
                new CreateBookingRequest(CONCERT_ID, Set.of(SEAT_ID), "fan@example.com"));
    }

    @Test
    void holdNotOverYet_bookingIsNotReportedOverdue() {
        BookingResponse booking = holdSeat();

        Instant beforeEnd = booking.holdExpiresAt().minusSeconds(1);

        assertThat(bookingService.findOverdueBookingIds(beforeEnd)).doesNotContain(booking.id());
    }

    @Test
    void holdOver_bookingIsExpiredAndSeatReleased() {
        BookingResponse booking = holdSeat();
        assertThat(seatRepository.findById(SEAT_ID).orElseThrow().getStatus()).isEqualTo(SeatStatus.HELD);

        Instant afterEnd = booking.holdExpiresAt().plusSeconds(1);
        assertThat(bookingService.findOverdueBookingIds(afterEnd)).containsExactly(booking.id());

        bookingService.expireBooking(booking.id(), afterEnd);

        Booking saved = bookingRepository.findById(booking.id()).orElseThrow();
        assertThat(saved.getBookingStatus()).isEqualTo(BookingStatus.EXPIRED);

        SeatInventory seat = seatRepository.findById(SEAT_ID).orElseThrow();
        assertThat(seat.getStatus()).isEqualTo(SeatStatus.AVAILABLE);
        assertThat(seat.getBookingId()).isNull();

        // An expired booking is no longer picked up by the job.
        assertThat(bookingService.findOverdueBookingIds(afterEnd)).isEmpty();
    }

    @Test
    void releasedSeat_canBeBookedAgain() {
        BookingResponse first = holdSeat();
        bookingService.expireBooking(first.id(), first.holdExpiresAt().plusSeconds(1));

        BookingResponse second = holdSeat();

        assertThat(second.status()).isEqualTo(BookingStatus.PENDING);
        assertThat(seatRepository.findById(SEAT_ID).orElseThrow().getBookingId()).isEqualTo(second.id());
    }
}
