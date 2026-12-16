package payment.mock;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix="payment.mock")
public record MockPaymentProperties(
        double failureRate,
        Duration minDelay,
        Duration maxDelay
) {
}
