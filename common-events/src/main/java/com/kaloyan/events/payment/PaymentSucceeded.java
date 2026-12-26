package com.kaloyan.events.payment;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record PaymentSucceeded(
        UUID eventID,
        Instant occurredAt,
        Long bookingId,
        BigDecimal amount,
        String paymentReference
) {
    public static PaymentSucceeded of(
            Long bookingId,
            BigDecimal amount,
            String paymentReference
    )
    {
        return new PaymentSucceeded(UUID.randomUUID(),Instant.now(),bookingId,amount, paymentReference);
    }
}
