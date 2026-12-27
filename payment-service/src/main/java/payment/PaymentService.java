package payment;

import com.kaloyan.events.payment.PaymentFailed;
import com.kaloyan.events.payment.PaymentSucceeded;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import payment.gateway.PaymentResult;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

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
            // Postgres keeps microseconds; without this a re-published event would differ from the first one.
            payment.complete(result, clock.instant().truncatedTo(ChronoUnit.MICROS));
        }
        publishResult(payment);
    }

    @Transactional
    public void republishResult(Long bookingId) {
        publishResult(findPayment(bookingId));
    }

    private Payment findPayment(Long bookingId) {
        return paymentRepository.findByBookingId(bookingId)
                .orElseThrow(() -> new IllegalStateException("No payment for booking " + bookingId));
    }

    private void publishResult(Payment payment) {
        UUID eventId = resultEventId(payment.getBookingId());
        Object event = switch (payment.getStatus()) {
            case SUCCEEDED -> new PaymentSucceeded(eventId, payment.getCompletedAt(),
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
        return UUID.nameUUIDFromBytes(("payment-result-" + bookingId).getBytes(StandardCharsets.UTF_8));
    }
}
