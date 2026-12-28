package payment.stripe;

import com.stripe.StripeClient;
import com.stripe.exception.StripeException;
import com.stripe.model.Refund;
import com.stripe.model.checkout.Session;
import com.stripe.net.RequestOptions;
import com.stripe.param.RefundCreateParams;
import com.stripe.param.checkout.SessionCreateParams;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import payment.gateway.PendingCheckout;

import java.time.Instant;

/** The only class that calls Stripe. Tests replace it, so they never reach the network. */
@Component
@ConditionalOnProperty(name = "payment.provider", havingValue = "stripe")
public class StripeApi {
    private final StripeClient client;

    public StripeApi(StripeClient client) {
        this.client = client;
    }

    public record NewCheckout(
            Long bookingId,
            long amountInCents,
            String customerEmail,
            Instant expiresAt,
            String successUrl,
            String cancelUrl
    ) {
    }

    public PendingCheckout createCheckoutSession(NewCheckout checkout, String idempotencyKey) {
        String bookingId = checkout.bookingId().toString();
        SessionCreateParams params = SessionCreateParams.builder()
                .setMode(SessionCreateParams.Mode.PAYMENT)
                .setCustomerEmail(checkout.customerEmail())
                .setClientReferenceId(bookingId)
                .putMetadata("bookingId", bookingId)
                .setExpiresAt(checkout.expiresAt().getEpochSecond())
                .setSuccessUrl(checkout.successUrl())
                .setCancelUrl(checkout.cancelUrl())
                .addLineItem(SessionCreateParams.LineItem.builder()
                        .setQuantity(1L)
                        .setPriceData(SessionCreateParams.LineItem.PriceData.builder()
                                .setCurrency("eur")
                                .setUnitAmount(checkout.amountInCents())
                                .setProductData(SessionCreateParams.LineItem.PriceData.ProductData.builder()
                                        .setName("Concert tickets, booking " + bookingId)
                                        .build())
                                .build())
                        .build())
                .build();
        try {
            Session session = client.v1().checkout().sessions().create(params, withKey(idempotencyKey));
            return new PendingCheckout(session.getId(), session.getUrl(),
                    Instant.ofEpochSecond(session.getExpiresAt()));
        } catch (StripeException e) {
            throw new StripeCallException("Could not create a checkout session for booking " + bookingId, e);
        }
    }

    /** Refunds the whole payment. */
    public void refund(String paymentIntentId, String idempotencyKey) {
        RefundCreateParams params = RefundCreateParams.builder().setPaymentIntent(paymentIntentId).build();
        try {
            Refund refund = client.v1().refunds().create(params, withKey(idempotencyKey));
            if ("failed".equals(refund.getStatus()) || "canceled".equals(refund.getStatus())) {
                throw new IllegalStateException(
                        "Refund " + refund.getId() + " of " + paymentIntentId + " is " + refund.getStatus());
            }
        } catch (StripeException e) {
            // Stripe forgets idempotency keys after a day; a repeated refund then gets this answer.
            if ("charge_already_refunded".equals(e.getCode())) {
                return;
            }
            throw new StripeCallException("Could not refund " + paymentIntentId, e);
        }
    }

    private static RequestOptions withKey(String idempotencyKey) {
        return RequestOptions.builder().setIdempotencyKey(idempotencyKey).build();
    }
}
