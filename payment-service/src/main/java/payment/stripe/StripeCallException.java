package payment.stripe;

/** A failed call to Stripe. The Kafka error handler retries it. */
public class StripeCallException extends RuntimeException {
    public StripeCallException(String message, Throwable cause) {
        super(message, cause);
    }
}
