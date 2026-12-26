package com.kaloyan.events.booking;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record BookingRequested(
        UUID eventID,
        Instant occurredAt,
        Long bookingId,
        Long concertId,
        List<Long> seatsIds,
        String customerEmail,
        BigDecimal amount
) {
    public static BookingRequested of(Long bookingId, Long concertId, List<Long> seatsIds, String customerEmail, BigDecimal amount) {
        return new BookingRequested(UUID.randomUUID(), Instant.now(), bookingId, concertId, seatsIds, customerEmail, amount);
    }
}
