package payment;

import com.kaloyan.events.booking.BookingCanceled;
import com.kaloyan.events.booking.BookingRequested;
import com.kaloyan.events.booking.CancellationReason;
import com.kaloyan.events.Topics;
import org.springframework.kafka.annotation.KafkaHandler;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import payment.gateway.PaymentGateway;
import payment.gateway.PaymentResult;
import payment.gateway.PendingCheckout;
import payment.gateway.StartedPayment;

@Component
@KafkaListener(topics = Topics.BOOKING_EVENTS)
public class BookingEventsListener {
    private final PaymentService paymentService;
    private final PaymentGateway paymentGateway;

    public BookingEventsListener(PaymentService paymentService, PaymentGateway paymentGateway) {
        this.paymentService = paymentService;
        this.paymentGateway = paymentGateway;
    }

    /**
     * Starts the payment of a booking at most once, however often its request is delivered.
     * Not transactional on purpose: no database transaction may stay open during the gateway call.
     */
    @KafkaHandler
    public void onBookingRequested(BookingRequested event) {
        Payment payment = paymentService.claim(event.bookingId(), event.amount());

        if (payment.getStatus() != PaymentStatus.PROCESSING) {
            // The previous run may have stopped before its event reached the consumers.
            paymentService.republish(payment.getBookingId());
            return;
        }

        // Either a new payment, or one whose previous run stopped halfway.
        // The booking id as idempotency key makes the second case safe to repeat.
        StartedPayment started = paymentGateway.startPayment(payment.getBookingId(), payment.getAmount(),
                event.customerEmail(), payment.getBookingId().toString());
        switch (started) {
            case PaymentResult result -> paymentService.complete(payment.getBookingId(), result);
            case PendingCheckout checkout -> paymentService.awaitCustomer(payment.getBookingId(), checkout);
        }
    }

    /**
     * Refunds a payment that arrived after the booking had expired. Not transactional, like above.
     * If a run stops between the two steps, the next one repeats the refund with the same key.
     */
    @KafkaHandler
    public void onBookingCanceled(BookingCanceled event) {
        if (event.reason() != CancellationReason.PAID_AFTER_EXPIRY) {
            return;
        }
        paymentService.findPaymentToRefund(event.bookingId()).ifPresent(payment -> {
            paymentGateway.refund(payment.getBookingId(), payment.getPaymentIntentId());
            paymentService.markRefunded(payment.getBookingId());
        });
    }

    @KafkaHandler(isDefault = true)
    public void ignoreOtherEvents(Object event) {
    }
}
