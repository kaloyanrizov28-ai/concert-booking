package com.kaloyan.booking.booking;


import com.kaloyan.events.booking.BookingCanceled;
import com.kaloyan.events.booking.BookingConfirmed;
import com.kaloyan.events.booking.BookingEvent;
import com.kaloyan.events.booking.BookingRequested;
import com.kaloyan.events.Topics;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class BookingEventPublisher {
    private final KafkaTemplate<String, Object> kafkaTemplate;

    public BookingEventPublisher(KafkaTemplate<String, Object> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }


    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onBookingRequested(BookingRequested event) {
        String key = event.bookingId().toString();

        kafkaTemplate.send(Topics.BOOKING_EVENTS, key, event);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onBookingEvent(BookingEvent bookingEvent) {
    String key = bookingEvent.bookingId().toString();
    kafkaTemplate.send(Topics.BOOKING_EVENTS, key, bookingEvent);}
    }

