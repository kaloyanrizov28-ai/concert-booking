package com.kaloyan.booking.booking;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BookingTest {

    // Far in the future on purpose: if the entity ever reads the system clock
    // instead of the "now" it is given, these tests fail.
    private static final Instant CREATED = Instant.parse("2030-01-01T10:00:00Z");
    private static final Duration HOLD = Duration.ofMinutes(5);
    private static final Instant EXPIRES = CREATED.plus(HOLD);

    private static Booking pendingBooking() {
        return Booking.create(7L, "fan@example.com", new BigDecimal("50.00"), CREATED, HOLD);
    }

    @Test
    void isExpired_beforeHoldEnds_isFalse() {
        assertThat(pendingBooking().isExpired(EXPIRES.minusSeconds(1))).isFalse();
    }

    @Test
    void isExpired_exactlyAtHoldEnd_isFalse() {
        assertThat(pendingBooking().isExpired(EXPIRES)).isFalse();
    }

    @Test
    void isExpired_afterHoldEnds_isTrue() {
        assertThat(pendingBooking().isExpired(EXPIRES.plusSeconds(1))).isTrue();
    }

    @Test
    void expire_pendingAndOverdue_setsStatusExpired() {
        Booking booking = pendingBooking();

        booking.expire(EXPIRES.plusSeconds(1));

        assertThat(booking.getBookingStatus()).isEqualTo(BookingStatus.EXPIRED);
    }

    @Test
    void expire_holdNotOverYet_throwsAndStaysPending() {
        Booking booking = pendingBooking();

        assertThatThrownBy(() -> booking.expire(EXPIRES.minusSeconds(1)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Booking is not expired");
        assertThat(booking.getBookingStatus()).isEqualTo(BookingStatus.PENDING);
    }

    @Test
    void expire_notPending_throws() {
        Booking booking = pendingBooking();
        ReflectionTestUtils.setField(booking, "bookingStatus", BookingStatus.CONFIRMED);

        assertThatThrownBy(() -> booking.expire(EXPIRES.plusSeconds(1)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Only PENDING Bookings can be expired");
        assertThat(booking.getBookingStatus()).isEqualTo(BookingStatus.CONFIRMED);
    }
}
