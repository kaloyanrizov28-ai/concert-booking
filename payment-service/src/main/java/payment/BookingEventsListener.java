package payment;

import com.kaloyan.events.booking.BookingRequested;
import com.kaloyan.events.Topics;
import org.springframework.kafka.annotation.KafkaHandler;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import payment.gateway.PaymentGateway;
import payment.gateway.PaymentResult;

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
     * Charges a booking at most once, however often its request is delivered.
     * Not transactional on purpose: no database transaction may stay open during the gateway call.
     */
    @KafkaHandler
    public void onBookingRequested(BookingRequested event) {
        Payment payment = paymentService.claim(event.bookingId(), event.amount());

        if (payment.isCompleted()) {
            // The previous run may have stopped before its result reached the consumers.
            paymentService.republishResult(payment.getBookingId());
            return;
        }

        // Either a new payment, or one whose previous run stopped halfway.
        // The booking id as idempotency key makes the second case safe to repeat.
        PaymentResult result = paymentGateway.charge(
                payment.getBookingId(), payment.getAmount(), payment.getBookingId().toString());
        paymentService.complete(payment.getBookingId(), result);
    }

    @KafkaHandler(isDefault = true)
    public void ignoreOtherEvents(Object event) {
    }
}
