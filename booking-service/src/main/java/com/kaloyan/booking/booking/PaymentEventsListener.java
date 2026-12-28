package com.kaloyan.booking.booking;

import com.kaloyan.events.Topics;
import com.kaloyan.events.payment.PaymentFailed;
import com.kaloyan.events.payment.PaymentSessionCreated;
import com.kaloyan.events.payment.PaymentSucceeded;
import org.springframework.kafka.annotation.KafkaHandler;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component

@KafkaListener(topics = Topics.PAYMENT_EVENTS)
public class PaymentEventsListener {
    private final BookingService bookingService;

    public PaymentEventsListener(BookingService bookingService) {
        this.bookingService = bookingService;
    }

    @KafkaHandler
    public void handlePaymentSucceeded(PaymentSucceeded paymentSucceeded) {
        bookingService.handlePaymentSucceeded(paymentSucceeded);
    }

    @KafkaHandler
    public void handlePaymentFailed(PaymentFailed paymentFailed) {
        bookingService.handlePaymentFailed(paymentFailed);
    }

    @KafkaHandler
    public void handlePaymentSessionCreated(PaymentSessionCreated paymentSessionCreated) {
        bookingService.handlePaymentSessionCreated(paymentSessionCreated);
    }

    @KafkaHandler(isDefault = true)
    public void handleOtherEvents(Object event) {
        //this is used for handling other booking events.
    }
}
