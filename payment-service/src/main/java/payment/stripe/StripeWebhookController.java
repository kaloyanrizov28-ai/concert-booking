package payment.stripe;

import com.stripe.exception.SignatureVerificationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import payment.PaymentService;
import payment.stripe.StripeWebhookParser.StripeEvent;

/** Receives the results of checkout sessions from Stripe. */
@RestController
@RequestMapping("/webhooks/stripe")
@ConditionalOnProperty(name = "payment.provider", havingValue = "stripe")
public class StripeWebhookController {
    private static final Logger log = LoggerFactory.getLogger(StripeWebhookController.class);

    private final StripeWebhookParser parser;
    private final PaymentService paymentService;

    public StripeWebhookController(StripeWebhookParser parser, PaymentService paymentService) {
        this.parser = parser;
        this.paymentService = paymentService;
    }

    /**
     * Only stores the result; the outbox publishes it afterwards, so Stripe gets its answer quickly.
     * Any 2xx tells Stripe the event was received. After an error it sends the event again.
     */
    @PostMapping
    public ResponseEntity<Void> receive(
            @RequestBody String payload,
            @RequestHeader("Stripe-Signature") String signature) {
        StripeEvent event;
        try {
            event = parser.parse(payload, signature);
        } catch (SignatureVerificationException e) {
            log.warn("Rejected a Stripe webhook: {}", e.getMessage());
            return ResponseEntity.badRequest().build();
        }

        log.info("Received Stripe event {} of type {}", event.id(), event.type());
        switch (event.type()) {
            // Some payment methods confirm the money only later: "completed" is then still unpaid,
            // and one of the two async events follows.
            case "checkout.session.completed", "checkout.session.async_payment_succeeded" -> {
                if (event.paid()) {
                    paymentService.checkoutPaid(event.sessionId(), event.paymentIntentId());
                }
            }
            case "checkout.session.async_payment_failed" ->
                    paymentService.checkoutFailed(event.sessionId(), "Payment failed");
            case "checkout.session.expired" ->
                    paymentService.checkoutFailed(event.sessionId(), "Checkout expired");
            default -> log.debug("Ignored Stripe event type {}", event.type());
        }
        return ResponseEntity.ok().build();
    }
}
