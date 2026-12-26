package com.kaloyan.events.booking;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record BookingConfirmed(
        UUID eventId,
        Instant occurredAt,
        Long bookingId,
        Long concertId,
        List<Long> seatIds,
        String customerEmail,
        BigDecimal amount
) implements BookingEvent {
    public static BookingConfirmed of(Long bookingId, Long concertId, List<Long> seatIds,
                                      String customerEmail, BigDecimal amount) {
        return new BookingConfirmed(UUID.randomUUID(), Instant.now(),
                bookingId, concertId, seatIds, customerEmail, amount);
    }
}
