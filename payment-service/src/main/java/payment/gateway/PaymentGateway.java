package payment.gateway;

import java.math.BigDecimal;

public interface PaymentGateway {
    PaymentResult payment(Long bookingId, BigDecimal amount);
}
