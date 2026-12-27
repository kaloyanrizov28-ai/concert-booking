package payment.gateway;

import java.math.BigDecimal;

public interface PaymentGateway {
    /**
     * Charges the customer. Calls with the same idempotency key charge at most once
     * and return the result of the first call.
     */
    PaymentResult charge(Long bookingId, BigDecimal amount, String idempotencyKey);
}
