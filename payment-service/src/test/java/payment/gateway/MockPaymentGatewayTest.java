package payment.gateway;

import org.junit.jupiter.api.Test;
import payment.mock.MockPaymentProperties;

import java.math.BigDecimal;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class MockPaymentGatewayTest {

    private static final BigDecimal AMOUNT = new BigDecimal("50.00");
    private static final String EMAIL = "fan@example.com";

    @Test
    void paymentSucceedsWhenFailureRateIsZero() {
        PaymentResult result = gatewayWithFailureRate(0.0).startPayment(1L, AMOUNT, EMAIL, "1");

        assertThat(result.success()).isTrue();
        assertThat(result.reference()).startsWith("MOCK-");
        assertThat(result.failureReason()).isNull();
    }

    @Test
    void paymentFailsWhenFailureRateIsOneHundredPercent() {
        PaymentResult result = gatewayWithFailureRate(1.0).startPayment(1L, AMOUNT, EMAIL, "1");

        assertThat(result.success()).isFalse();
        assertThat(result.reference()).isNull();
        assertThat(result.failureReason()).isNotBlank();
    }

    @Test
    void sameIdempotencyKeyAlwaysReturnsTheFirstResult() {
        MockPaymentGateway gateway = gatewayWithFailureRate(0.5);

        // Many keys, so that both successes and failures are covered.
        for (long bookingId = 1; bookingId <= 50; bookingId++) {
            String key = String.valueOf(bookingId);
            PaymentResult first = gateway.startPayment(bookingId, AMOUNT, EMAIL, key);

            for (int i = 0; i < 10; i++) {
                assertThat(gateway.startPayment(bookingId, AMOUNT, EMAIL, key)).isEqualTo(first);
            }
        }
    }

    @Test
    void differentIdempotencyKeysAreChargedSeparately() {
        MockPaymentGateway gateway = gatewayWithFailureRate(0.0);

        assertThat(gateway.startPayment(1L, AMOUNT, EMAIL, "1").reference())
                .isNotEqualTo(gateway.startPayment(2L, AMOUNT, EMAIL, "2").reference());
    }

    private static MockPaymentGateway gatewayWithFailureRate(double failureRate) {
        // Zero delay keeps the tests fast
        return new MockPaymentGateway(new MockPaymentProperties(failureRate, Duration.ZERO, Duration.ZERO));
    }
}
