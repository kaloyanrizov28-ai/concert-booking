package com.kaloyan.events.booking;

import java.time.Instant;
import java.util.UUID;

public record BookingExpired(
        UUID eventId,
        Instant occurredAt,
        Long bookingId,
        Long concertId
) implements BookingEvent {
    public static BookingExpired of(Long bookingId, Long concertId) {
        return new BookingExpired(UUID.randomUUID(), Instant.now(), bookingId, concertId);
    }
}
