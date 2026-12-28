package payment.gateway;

/** What a provider answers to a new payment: the final result, or a page where the customer still has to pay. */
public sealed interface StartedPayment permits PaymentResult, PendingCheckout {
}
