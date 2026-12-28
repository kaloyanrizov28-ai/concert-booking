package payment.gateway;

import java.math.BigDecimal;

/** A payment provider. The one in use is chosen with the property payment.provider. */
public interface PaymentGateway {
    /**
     * Charges the customer, or opens a checkout page where they can pay. Calls with the same
     * idempotency key do this at most once and return the result of the first call.
     */
    StartedPayment startPayment(Long bookingId, BigDecimal amount, String customerEmail, String idempotencyKey);

    /** Sends the whole amount back. Safe to repeat for the same booking. */
    default void refund(Long bookingId, String paymentIntentId) {
        // Reached when Stripe took the payment and the service was then switched to another provider.
        // Failing moves the event to the dead letter topic, where the refund is not forgotten.
        throw new IllegalStateException("The configured payment provider cannot refund booking " + bookingId);
    }
}
