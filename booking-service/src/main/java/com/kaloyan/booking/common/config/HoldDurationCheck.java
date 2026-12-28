package com.kaloyan.booking.common.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Stops the application if seats would be released while the customer can still pay for them.
 * The session TTL belongs to payment-service, so it has to be repeated here; 0 means there is no checkout page.
 */
@Component
public class HoldDurationCheck {

    public HoldDurationCheck(
            @Value("${booking.hold-duration}") Duration holdDuration,
            @Value("${booking.payment-session-ttl}") Duration paymentSessionTtl) {
        if (paymentSessionTtl.isPositive() && holdDuration.compareTo(paymentSessionTtl) <= 0) {
            throw new IllegalStateException("booking.hold-duration (" + holdDuration
                    + ") must be longer than booking.payment-session-ttl (" + paymentSessionTtl + ")");
        }
    }
}
