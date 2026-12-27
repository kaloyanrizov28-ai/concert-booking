package payment.gateway;

import org.junit.jupiter.api.Test;
import payment.mock.MockPaymentProperties;

import java.math.BigDecimal;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class MockPaymentGatewayTest {

    private static final BigDecimal AMOUNT = new BigDecimal("50.00");

    @Test
    void paymentSucceedsWhenFailureRateIsZero() {
        PaymentResult result = gatewayWithFailureRate(0.0).charge(1L, AMOUNT, "1");

        assertThat(result.success()).isTrue();
        assertThat(result.reference()).startsWith("MOCK-");
        assertThat(result.failureReason()).isNull();
    }

    @Test
    void paymentFailsWhenFailureRateIsOneHundredPercent() {
        PaymentResult result = gatewayWithFailureRate(1.0).charge(1L, AMOUNT, "1");

        assertThat(result.success()).isFalse();
        assertThat(result.reference()).isNull();
        assertThat(result.failureReason()).isNotBlank();
    }

    @Test
    void sameIdempotencyKeyAlwaysReturnsTheFirstResult() {
        PaymentGateway gateway = gatewayWithFailureRate(0.5);

        // Many keys, so that both successes and failures are covered.
        for (long bookingId = 1; bookingId <= 50; bookingId++) {
            String key = String.valueOf(bookingId);
            PaymentResult first = gateway.charge(bookingId, AMOUNT, key);

            for (int i = 0; i < 10; i++) {
                assertThat(gateway.charge(bookingId, AMOUNT, key)).isEqualTo(first);
            }
        }
    }

    @Test
    void differentIdempotencyKeysAreChargedSeparately() {
        PaymentGateway gateway = gatewayWithFailureRate(0.0);

        assertThat(gateway.charge(1L, AMOUNT, "1").reference())
                .isNotEqualTo(gateway.charge(2L, AMOUNT, "2").reference());
    }

    private static PaymentGateway gatewayWithFailureRate(double failureRate) {
        // Zero delay keeps the tests fast
        return new MockPaymentGateway(new MockPaymentProperties(failureRate, Duration.ZERO, Duration.ZERO));
    }
}
