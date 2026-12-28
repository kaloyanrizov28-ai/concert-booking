package payment.gateway;

import java.time.Instant;

public record PendingCheckout(String sessionId, String checkoutUrl, Instant expiresAt) implements StartedPayment {
}
