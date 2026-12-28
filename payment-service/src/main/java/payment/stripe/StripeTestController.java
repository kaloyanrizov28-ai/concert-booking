package payment.stripe;

import com.stripe.StripeClient;
import com.stripe.exception.CardException;
import com.stripe.exception.StripeException;
import com.stripe.model.PaymentIntent;
import com.stripe.model.checkout.Session;
import com.stripe.param.PaymentIntentCreateParams;
import com.stripe.param.checkout.SessionCreateParams;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.math.BigDecimal;
import java.net.URI;

/**
 * Manual check of the Stripe connection. It is separate from the booking flow: no payment row, no events.
 * Only exists when a Stripe test key is configured, so it can never charge a real card.
 */
@RestController
@RequestMapping("/test/payments")
@ConditionalOnExpression("'${STRIPE_SECRET_KEY:}'.startsWith('sk_test_')")
public class StripeTestController {
    private final StripeClient stripeClient;

    public StripeTestController(@Value("${STRIPE_SECRET_KEY}") String secretKey) {
        this.stripeClient = new StripeClient(secretKey);
    }

    public record TestPaymentResponse(String paymentIntentId, String status, String error) {
    }

    /** @param paymentMethod a Stripe test payment method, e.g. pm_card_visa or pm_card_chargeDeclined */
    @PostMapping
    public ResponseEntity<TestPaymentResponse> pay(
            @RequestParam(defaultValue = "50.00") BigDecimal amount,
            @RequestParam(defaultValue = "pm_card_visa") String paymentMethod) {
        long cents;
        try {
            cents = amount.movePointRight(2).longValueExact();
        } catch (ArithmeticException e) {
            return ResponseEntity.badRequest()
                    .body(new TestPaymentResponse(null, null, "Amount can have at most 2 decimals"));
        }

        PaymentIntentCreateParams params = PaymentIntentCreateParams.builder()
                .setAmount(cents)
                .setCurrency("eur")
                .setPaymentMethod(paymentMethod)
                .setConfirm(true)
                // There is no browser here, so payment methods that need a redirect cannot work.
                .setAutomaticPaymentMethods(PaymentIntentCreateParams.AutomaticPaymentMethods.builder()
                        .setEnabled(true)
                        .setAllowRedirects(PaymentIntentCreateParams.AutomaticPaymentMethods.AllowRedirects.NEVER)
                        .build())
                .build();
        try {
            PaymentIntent intent = stripeClient.v1().paymentIntents().create(params);
            return ResponseEntity.ok(new TestPaymentResponse(intent.getId(), intent.getStatus(), null));
        } catch (CardException e) {
            return ResponseEntity.status(HttpStatus.PAYMENT_REQUIRED)
                    .body(new TestPaymentResponse(null, "declined", e.getMessage()));
        } catch (StripeException e) {
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                    .body(new TestPaymentResponse(null, null, e.getMessage()));
        }
    }

    /** Open in a browser: redirects to Stripe's payment page, where a test card can be typed in. */
    @GetMapping("/checkout")
    public ResponseEntity<TestPaymentResponse> checkout(@RequestParam(defaultValue = "50.00") BigDecimal amount) {
        long cents;
        try {
            cents = amount.movePointRight(2).longValueExact();
        } catch (ArithmeticException e) {
            return ResponseEntity.badRequest()
                    .body(new TestPaymentResponse(null, null, "Amount can have at most 2 decimals"));
        }

        String baseUrl = ServletUriComponentsBuilder.fromCurrentContextPath().toUriString() + "/test/payments";
        SessionCreateParams params = SessionCreateParams.builder()
                .setMode(SessionCreateParams.Mode.PAYMENT)
                // Stripe replaces the placeholder with the real session id.
                .setSuccessUrl(baseUrl + "/result?sessionId={CHECKOUT_SESSION_ID}")
                .addLineItem(SessionCreateParams.LineItem.builder()
                        .setQuantity(1L)
                        .setPriceData(SessionCreateParams.LineItem.PriceData.builder()
                                .setCurrency("eur")
                                .setUnitAmount(cents)
                                .setProductData(SessionCreateParams.LineItem.PriceData.ProductData.builder()
                                        .setName("Test concert ticket")
                                        .build())
                                .build())
                        .build())
                .build();
        try {
            Session session = stripeClient.v1().checkout().sessions().create(params);
            return ResponseEntity.status(HttpStatus.SEE_OTHER).location(URI.create(session.getUrl())).build();
        } catch (StripeException e) {
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                    .body(new TestPaymentResponse(null, null, e.getMessage()));
        }
    }

    /** Stripe sends the browser here after the payment. Asks Stripe for the status instead of trusting the URL. */
    @GetMapping("/result")
    public ResponseEntity<TestPaymentResponse> result(@RequestParam String sessionId) {
        try {
            Session session = stripeClient.v1().checkout().sessions().retrieve(sessionId);
            return ResponseEntity.ok(
                    new TestPaymentResponse(session.getPaymentIntent(), session.getPaymentStatus(), null));
        } catch (StripeException e) {
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                    .body(new TestPaymentResponse(null, null, e.getMessage()));
        }
    }
}
