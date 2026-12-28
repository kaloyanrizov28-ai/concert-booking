package com.kaloyan.events.payment;

import java.time.Instant;
import java.util.UUID;

/** The customer can now pay at checkoutUrl, until expiresAt. The result follows as a separate event. */
public record PaymentSessionCreated(
        UUID eventId,
        Instant occurredAt,
        Long bookingId,
        String checkoutUrl,
        Instant expiresAt
) {
    public static PaymentSessionCreated of(Long bookingId, String checkoutUrl, Instant expiresAt) {
        return new PaymentSessionCreated(UUID.randomUUID(), Instant.now(), bookingId, checkoutUrl, expiresAt);
    }
}
