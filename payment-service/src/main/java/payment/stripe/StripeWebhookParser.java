package payment.stripe;

import com.stripe.exception.EventDataObjectDeserializationException;
import com.stripe.exception.SignatureVerificationException;
import com.stripe.model.Event;
import com.stripe.model.checkout.Session;
import com.stripe.net.Webhook;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Checks that a webhook really comes from Stripe and turns it into our own type. */
@Component
@ConditionalOnProperty(name = "payment.provider", havingValue = "stripe")
public class StripeWebhookParser {
    private final StripeProperties properties;

    public StripeWebhookParser(StripeProperties properties) {
        this.properties = properties;
    }

    /** The session fields are null for events that are not about a checkout session. */
    public record StripeEvent(String id, String type, String sessionId, String paymentIntentId, boolean paid) {
    }

    /** @param payload the raw body, because the signature covers the exact text that Stripe sent */
    public StripeEvent parse(String payload, String signature) throws SignatureVerificationException {
        // Also rejects signatures older than 5 minutes, so a captured request cannot be replayed later.
        Webhook.Signature.verifyHeader(payload, signature, properties.webhookSecret(), Webhook.DEFAULT_TOLERANCE);

        // "Without verification" because it was done above, before parsing anything from an unknown caller.
        Event event = Webhook.constructEventWithoutVerification(payload);
        if (!event.getType().startsWith("checkout.session.")) {
            return new StripeEvent(event.getId(), event.getType(), null, null, false);
        }
        try {
            // getObject() is empty when the event's API version differs from the SDK's. The few fields
            // used here exist in all versions, so reading them anyway is fine.
            Session session = (Session) event.getDataObjectDeserializer().deserializeUnsafe();
            return new StripeEvent(event.getId(), event.getType(), session.getId(),
                    session.getPaymentIntent(), "paid".equals(session.getPaymentStatus()));
        } catch (EventDataObjectDeserializationException e) {
            throw new IllegalStateException("Cannot read the session in Stripe event " + event.getId(), e);
        }
    }
}
