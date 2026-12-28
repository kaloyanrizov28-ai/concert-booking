package payment.gateway;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import payment.mock.MockPaymentProperties;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

@Component
@ConditionalOnProperty(name = "payment.provider", havingValue = "mock", matchIfMissing = true)
public class MockPaymentGateway implements PaymentGateway {

    private static final Logger log = LoggerFactory.getLogger(MockPaymentGateway.class);

    private final MockPaymentProperties properties;

    // A real provider stores these on its side; the mock forgets them on restart.
    private final Map<String, PaymentResult> resultsByKey = new ConcurrentHashMap<>();

    public MockPaymentGateway(MockPaymentProperties properties) {
        this.properties = properties;
    }

    @Override
    public PaymentResult startPayment(Long bookingId, BigDecimal amount, String customerEmail, String idempotencyKey) {
        // Atomic per key: a concurrent call with the same key waits for the first result.
        return resultsByKey.computeIfAbsent(idempotencyKey, key -> processCharge(bookingId, amount));
    }

    private PaymentResult processCharge(Long bookingId, BigDecimal amount) {
        simulateProcessingTime(bookingId);

        if (ThreadLocalRandom.current().nextDouble() < properties.failureRate()) {
            log.info("Mock payment declined for booking {}", bookingId);
            return PaymentResult.failure("Payment declined by mock gateway");
        }

        String reference = "MOCK-" + UUID.randomUUID();
        log.info("Mock payment of {} succeeded for booking {}, reference {}", amount, bookingId, reference);
        return PaymentResult.success(reference);
    }

    private void simulateProcessingTime(Long bookingId) {
        long minMillis = properties.minDelay().toMillis();
        long maxMillis = properties.maxDelay().toMillis();
        long delayMillis = ThreadLocalRandom.current().nextLong(minMillis, maxMillis + 1);

        log.debug("Processing mock payment for booking {} ({} ms)", bookingId, delayMillis);
        try {
            Thread.sleep(delayMillis);
        } catch (InterruptedException e) {
            // Not a declined payment: the outcome is unknown, so don't report a failure result.
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while processing payment for booking " + bookingId, e);
        }
    }
}
