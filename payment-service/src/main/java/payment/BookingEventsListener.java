package payment;

import com.kaloyan.events.booking.BookingRequested;
import com.kaloyan.events.payment.PaymentFailed;
import com.kaloyan.events.payment.PaymentSucceeded;
import com.kaloyan.events.Topics;
import org.springframework.kafka.annotation.KafkaHandler;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import payment.gateway.PaymentGateway;
import payment.gateway.PaymentResult;

@Component
@KafkaListener(topics = Topics.BOOKING_EVENTS)
public class BookingEventsListener {
    private final PaymentEventPublisher eventPublisher;
    private final PaymentGateway paymentGateway;

    public BookingEventsListener(PaymentEventPublisher eventPublisher, PaymentGateway paymentGateway) {
        this.eventPublisher = eventPublisher;
        this.paymentGateway = paymentGateway;
    }

    @KafkaHandler
    public void onBookingRequested(BookingRequested event) {
        PaymentResult result = paymentGateway.payment(event.bookingId(), event.amount());
        if (result.success()) {
            eventPublisher.publish(event.bookingId(), PaymentSucceeded.of(event.bookingId(), event.amount(), result.reference()));
        }
        else {
            eventPublisher.publish(event.bookingId(), PaymentFailed.of(event.bookingId(), result.failureReason()));
        }
    }

    @KafkaHandler(isDefault = true)
    public void ignoreOtherEvents(Object event) {
    }
}
