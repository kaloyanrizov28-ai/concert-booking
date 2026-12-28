package payment.stripe;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import payment.PaymentService;
import payment.gateway.PaymentGateway;
import payment.gateway.PendingCheckout;

import java.math.BigDecimal;
import java.time.Instant;

/** Opens a Stripe Checkout page. The result of the payment arrives later, through a webhook. */
@Component
@ConditionalOnProperty(name = "payment.provider", havingValue = "stripe")
public class StripePaymentGateway implements PaymentGateway {
    private final StripeApi stripeApi;
    private final StripeProperties properties;
    private final PaymentService paymentService;

    public StripePaymentGateway(StripeApi stripeApi, StripeProperties properties, PaymentService paymentService) {
        this.stripeApi = stripeApi;
        this.properties = properties;
        this.paymentService = paymentService;
    }

    @Override
    public PendingCheckout startPayment(Long bookingId, BigDecimal amount, String customerEmail, String idempotencyKey) {
        Instant expiresAt = paymentService.planCheckout(
                bookingId, properties.sessionTtl(), StripeProperties.RETRY_WINDOW);

        StripeApi.NewCheckout checkout = new StripeApi.NewCheckout(bookingId,
                amount.movePointRight(2).longValueExact(), customerEmail, expiresAt,
                properties.successUrl(), properties.cancelUrl());

        // Stripe rejects a known key with different parameters, so a new expiry needs a new key.
        // The session of the old key, if there is one, is harmless: nobody ever received its URL.
        return stripeApi.createCheckoutSession(checkout,
                "checkout-" + idempotencyKey + "-" + expiresAt.getEpochSecond());
    }

    @Override
    public void refund(Long bookingId, String paymentIntentId) {
        stripeApi.refund(paymentIntentId, "refund-" + bookingId + "-" + paymentIntentId);
    }
}
