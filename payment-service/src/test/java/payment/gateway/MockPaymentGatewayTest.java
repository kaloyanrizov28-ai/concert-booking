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
        PaymentResult result = gatewayWithFailureRate(0.0).payment(1L, AMOUNT);

        assertThat(result.success()).isTrue();
        assertThat(result.reference()).startsWith("MOCK-");
        assertThat(result.failureReason()).isNull();
    }

    @Test
    void paymentFailsWhenFailureRateIsOneHundredPercent() {
        PaymentResult result = gatewayWithFailureRate(1.0).payment(1L, AMOUNT);

        assertThat(result.success()).isFalse();
        assertThat(result.reference()).isNull();
        assertThat(result.failureReason()).isNotBlank();
    }

    private static PaymentGateway gatewayWithFailureRate(double failureRate) {
        // Zero delay keeps the tests fast
        return new MockPaymentGateway(new MockPaymentProperties(failureRate, Duration.ZERO, Duration.ZERO));
    }
}
