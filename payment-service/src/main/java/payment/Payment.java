package payment;

import jakarta.persistence.*;
import payment.gateway.PaymentResult;
import payment.gateway.PendingCheckout;

import java.math.BigDecimal;
import java.time.Instant;

/** The single payment of a booking. Rows are created by {@link PaymentRepository#insertIfAbsent}. */
@Entity
@Table(name = "payment")
public class Payment {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private Long bookingId;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PaymentStatus status;

    private String reference;

    private String failureReason;

    @Column(nullable = false)
    private Instant createdAt;

    private Instant completedAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PaymentProvider provider = PaymentProvider.MOCK;

    @Column(unique = true)
    private String providerSessionId;

    @Column(length = 2048)
    private String checkoutUrl;

    // Set before the session exists, see planCheckout.
    private Instant expiresAt;

    private String paymentIntentId;

    private Instant refundedAt;

    @Version
    private Long version;

    protected Payment() {

    }

    public void complete(PaymentResult result, Instant now) {
        if (isCompleted()) {
            throw new IllegalStateException("Payment for booking " + bookingId + " is already " + status);
        }
        this.status = result.success() ? PaymentStatus.SUCCEEDED : PaymentStatus.FAILED;
        this.reference = result.reference();
        this.failureReason = result.failureReason();
        this.completedAt = now;
    }

    /** Remembers the expiry that the provider will be asked for, so that a retry can ask for the same one. */
    public void planCheckout(Instant expiresAt) {
        requireStatus(PaymentStatus.PROCESSING);
        this.expiresAt = expiresAt;
    }

    public void awaitCustomer(PendingCheckout checkout) {
        requireStatus(PaymentStatus.PROCESSING);
        this.status = PaymentStatus.AWAITING_CUSTOMER;
        this.provider = PaymentProvider.STRIPE;
        this.providerSessionId = checkout.sessionId();
        this.checkoutUrl = checkout.checkoutUrl();
        this.expiresAt = checkout.expiresAt();
    }

    public void checkoutPaid(String paymentIntentId, Instant now) {
        requireStatus(PaymentStatus.AWAITING_CUSTOMER);
        this.paymentIntentId = paymentIntentId;
        complete(PaymentResult.success(paymentIntentId), now);
    }

    public void checkoutFailed(String reason, Instant now) {
        requireStatus(PaymentStatus.AWAITING_CUSTOMER);
        complete(PaymentResult.failure(reason), now);
    }

    public void refunded(Instant now) {
        requireStatus(PaymentStatus.SUCCEEDED);
        this.status = PaymentStatus.REFUNDED;
        this.refundedAt = now;
    }

    private void requireStatus(PaymentStatus expected) {
        if (status != expected) {
            throw new IllegalStateException(
                    "Payment for booking " + bookingId + " is " + status + ", expected " + expected);
        }
    }

    public boolean isCompleted() {
        return switch (status) {
            case PROCESSING, AWAITING_CUSTOMER -> false;
            case SUCCEEDED, FAILED, REFUNDED -> true;
        };
    }

    public Long getId() { return id; }
    public Long getBookingId() { return bookingId; }
    public BigDecimal getAmount() { return amount; }
    public PaymentStatus getStatus() { return status; }
    public String getReference() { return reference; }
    public String getFailureReason() { return failureReason; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getCompletedAt() { return completedAt; }
    public PaymentProvider getProvider() { return provider; }
    public String getProviderSessionId() { return providerSessionId; }
    public String getCheckoutUrl() { return checkoutUrl; }
    public Instant getExpiresAt() { return expiresAt; }
    public String getPaymentIntentId() { return paymentIntentId; }
    public Instant getRefundedAt() { return refundedAt; }
}
