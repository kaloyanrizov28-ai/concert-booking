package payment.stripe;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "payment.stripe")
public record StripeProperties(
        String secretKey,
        String webhookSecret,
        String successUrl,
        String cancelUrl,
        Duration sessionTtl
) {
    /** A session request can be repeated unchanged for this long, see StripePaymentGateway. */
    static final Duration RETRY_WINDOW = Duration.ofMinutes(1);

    // Stripe accepts an expiry between 30 minutes and 24 hours after the session is created.
    private static final Duration MIN_TTL = Duration.ofMinutes(30).plus(RETRY_WINDOW);
    private static final Duration MAX_TTL = Duration.ofHours(24);

    /** Called only when Stripe is the provider, so the mock runs without any of these values. */
    void validate() {
        require(secretKey != null && (secretKey.startsWith("sk_test_") || secretKey.startsWith("rk_test_")),
                "payment.stripe.secret-key (STRIPE_SECRET_KEY) must be a test mode key, starting with sk_test_");
        require(webhookSecret != null && webhookSecret.startsWith("whsec_"),
                "payment.stripe.webhook-secret (STRIPE_WEBHOOK_SECRET) must start with whsec_");
        require(successUrl != null && !successUrl.isBlank(), "payment.stripe.success-url is missing");
        require(cancelUrl != null && !cancelUrl.isBlank(), "payment.stripe.cancel-url is missing");
        require(sessionTtl != null && sessionTtl.compareTo(MIN_TTL) >= 0 && sessionTtl.compareTo(MAX_TTL) <= 0,
                "payment.stripe.session-ttl must be between 31m and 24h, but is " + sessionTtl);
    }

    private static void require(boolean valid, String message) {
        if (!valid) {
            throw new IllegalStateException(message);
        }
    }

    // The generated toString would print both secrets.
    @Override
    public String toString() {
        return "StripeProperties[successUrl=" + successUrl + ", cancelUrl=" + cancelUrl
                + ", sessionTtl=" + sessionTtl + "]";
    }
}
