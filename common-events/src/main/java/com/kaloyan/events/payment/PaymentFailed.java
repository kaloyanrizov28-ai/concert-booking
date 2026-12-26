package com.kaloyan.events.payment;

import java.time.Instant;
import java.util.UUID;

public record PaymentFailed(
        UUID eventId,
        Instant occurredAt,
        Long bookingId,
        String reason
) {
    public static PaymentFailed of( Long bookingId, String reason) {
        return new PaymentFailed(UUID.randomUUID(),Instant.now(),bookingId,reason);
    }
}
