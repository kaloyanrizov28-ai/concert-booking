package com.kaloyan.events.booking;

import java.time.Instant;
import java.util.UUID;

public record BookingCanceled(
        UUID eventId,
        Instant occurredAt,
        Long bookingId,
        Long concertId,
        String customerEmail,
        CancellationReason reason
) implements BookingEvent {
    public static BookingCanceled of(Long bookingId, Long concertId, String customerEmail, CancellationReason reason) {
        return new BookingCanceled(UUID.randomUUID(), Instant.now(),
                bookingId, concertId, customerEmail, reason);
    }
}
