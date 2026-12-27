package payment;

import jakarta.persistence.*;
import payment.gateway.PaymentResult;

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

    public boolean isCompleted() {
        return status != PaymentStatus.PROCESSING;
    }

    public Long getId() { return id; }
    public Long getBookingId() { return bookingId; }
    public BigDecimal getAmount() { return amount; }
    public PaymentStatus getStatus() { return status; }
    public String getReference() { return reference; }
    public String getFailureReason() { return failureReason; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getCompletedAt() { return completedAt; }
}
