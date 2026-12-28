package payment;

import com.kaloyan.events.payment.PaymentFailed;
import com.kaloyan.events.payment.PaymentSessionCreated;
import com.kaloyan.events.payment.PaymentSucceeded;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import payment.gateway.PaymentResult;
import payment.gateway.PendingCheckout;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

/** The database steps of a payment. Each one is a short transaction; the gateway is called between them. */
@Service
public class PaymentService {
    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);

    private final PaymentRepository paymentRepository;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final Clock clock;

    public PaymentService(PaymentRepository paymentRepository, ApplicationEventPublisher applicationEventPublisher, Clock clock) {
        this.paymentRepository = paymentRepository;
        this.applicationEventPublisher = applicationEventPublisher;
        this.clock = clock;
    }

    /** Creates the payment, or returns the existing one if the booking was already claimed. */
    @Transactional
    public Payment claim(Long bookingId, BigDecimal amount) {
        boolean created = paymentRepository.insertIfAbsent(bookingId, amount, clock.instant()) == 1;
        Payment payment = findPayment(bookingId);
        if (!created) {
            log.info("Booking {} already has a payment with status {}", bookingId, payment.getStatus());
        }
        return payment;
    }

    /** Stores the gateway result and writes the matching event to the outbox, both or neither. */
    @Transactional
    public void complete(Long bookingId, PaymentResult result) {
        Payment payment = findPayment(bookingId);
        // Another delivery of the same request may have finished first. Its stored result stays.
        if (!payment.isCompleted()) {
            payment.complete(result, now());
        }
        publishState(payment);
    }

    /**
     * Chooses when the checkout session will expire and stores it before the provider is called.
     * A retry then sends exactly the same request, which idempotency keys require.
     * A plan older than reuseFor is replaced, because the provider would find its expiry too close.
     */
    @Transactional
    public Instant planCheckout(Long bookingId, Duration ttl, Duration reuseFor) {
        Payment payment = findPayment(bookingId);
        Instant now = clock.instant();
        Instant planned = payment.getExpiresAt();
        if (planned != null && !planned.isBefore(now.plus(ttl).minus(reuseFor))) {
            return planned;
        }
        // Providers count in whole seconds.
        Instant expiresAt = now.plus(ttl).truncatedTo(ChronoUnit.SECONDS);
        payment.planCheckout(expiresAt);
        return expiresAt;
    }

    /** Stores the checkout page and tells booking-service about it, both or neither. */
    @Transactional
    public void awaitCustomer(Long bookingId, PendingCheckout checkout) {
        Payment payment = findPayment(bookingId);
        if (payment.getStatus() == PaymentStatus.PROCESSING) {
            payment.awaitCustomer(checkout);
        }
        publishState(payment);
    }

    @Transactional
    public void checkoutPaid(String sessionId, String paymentIntentId) {
        finishCheckout(sessionId, payment -> payment.checkoutPaid(paymentIntentId, now()));
    }

    @Transactional
    public void checkoutFailed(String sessionId, String reason) {
        finishCheckout(sessionId, payment -> payment.checkoutFailed(reason, now()));
    }

    // Only the first webhook finds the payment in AWAITING_CUSTOMER, so a repeated one has no effect.
    private void finishCheckout(String sessionId, Consumer<Payment> change) {
        Payment payment = paymentRepository.findByProviderSessionId(sessionId).orElse(null);
        if (payment == null) {
            // For example a session created by hand. Failing would only make the provider send it again.
            log.warn("No payment belongs to checkout session {}, ignoring its webhook", sessionId);
            return;
        }
        if (payment.getStatus() != PaymentStatus.AWAITING_CUSTOMER) {
            log.info("Ignoring webhook for booking {}: payment is already {}",
                    payment.getBookingId(), payment.getStatus());
            return;
        }
        change.accept(payment);
        log.info("Payment for booking {} is now {}", payment.getBookingId(), payment.getStatus());
        publishState(payment);
    }

    /** Empty if there is nothing to send back: a mock payment, or one that was already refunded. */
    @Transactional(readOnly = true)
    public Optional<Payment> findPaymentToRefund(Long bookingId) {
        Optional<Payment> refundable = paymentRepository.findByBookingId(bookingId)
                .filter(payment -> payment.getProvider() == PaymentProvider.STRIPE)
                .filter(payment -> payment.getStatus() == PaymentStatus.SUCCEEDED);
        if (refundable.isEmpty()) {
            log.info("Booking {} has no payment to refund", bookingId);
        }
        return refundable;
    }

    @Transactional
    public void markRefunded(Long bookingId) {
        Payment payment = findPayment(bookingId);
        if (payment.getStatus() != PaymentStatus.REFUNDED) {
            payment.refunded(now());
            log.info("Refunded booking {}", bookingId);
        }
    }

    /** Publishes the event of the current state again, with the same event id as the first time. */
    @Transactional
    public void republish(Long bookingId) {
        publishState(findPayment(bookingId));
    }

    // Postgres keeps microseconds; without this a re-published event would differ from the first one.
    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private Payment findPayment(Long bookingId) {
        return paymentRepository.findByBookingId(bookingId)
                .orElseThrow(() -> new IllegalStateException("No payment for booking " + bookingId));
    }

    private void publishState(Payment payment) {
        UUID eventId = resultEventId(payment.getBookingId());
        Object event = switch (payment.getStatus()) {
            case AWAITING_CUSTOMER -> new PaymentSessionCreated(sessionEventId(payment.getBookingId()),
                    now(), payment.getBookingId(), payment.getCheckoutUrl(), payment.getExpiresAt());
            // A refund does not change what was published: the payment did succeed.
            case SUCCEEDED, REFUNDED -> new PaymentSucceeded(eventId, payment.getCompletedAt(),
                    payment.getBookingId(), payment.getAmount(), payment.getReference());
            case FAILED -> new PaymentFailed(eventId, payment.getCompletedAt(),
                    payment.getBookingId(), payment.getFailureReason());
            case PROCESSING -> throw new IllegalStateException(
                    "Payment for booking " + payment.getBookingId() + " has no result yet");
        };
        applicationEventPublisher.publishEvent(event);
    }

    // A booking has one payment result, so its event always gets the same id.
    // Consumers that skip known event ids then recognise a re-published result as a duplicate.
    private static UUID resultEventId(Long bookingId) {
        return eventId("payment-result-" + bookingId);
    }

    private static UUID sessionEventId(Long bookingId) {
        return eventId("payment-session-" + bookingId);
    }

    private static UUID eventId(String name) {
        return UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8));
    }
}
