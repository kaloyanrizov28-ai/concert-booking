package payment;

public enum PaymentStatus {
    PROCESSING,
    /** A checkout page exists and the customer has not paid yet. */
    AWAITING_CUSTOMER,
    SUCCEEDED,
    FAILED,
    /** Was SUCCEEDED, and the money was sent back. */
    REFUNDED
}
