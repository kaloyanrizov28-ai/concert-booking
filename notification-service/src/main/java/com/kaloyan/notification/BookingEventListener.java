package com.kaloyan.notification;

import com.kaloyan.events.Topics;
import com.kaloyan.events.booking.BookingCanceled;
import com.kaloyan.events.booking.BookingConfirmed;
import com.kaloyan.events.booking.BookingEvent;
import com.kaloyan.events.booking.BookingExpired;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaHandler;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component

@KafkaListener(topics = Topics.BOOKING_EVENTS)
public class BookingEventListener {
    private static final Logger log = LoggerFactory.getLogger(BookingEventListener.class);


    @KafkaHandler
    public void handleBookingEvent(BookingEvent bookingEvent) {
        switch (bookingEvent){
            case BookingConfirmed confirmed -> {
                log.info("Booking confirmed: {}, seats: {}, total: {}", confirmed.bookingId(),confirmed.seatIds(),confirmed.amount() );
            }
            case BookingCanceled canceled -> {
                log.info("Booking {} was canceled: {}", canceled.bookingId(), canceled.reason());
            }
            case BookingExpired expired -> {
                log.info("Booking expired: {} because it was not paid in time", expired.bookingId());
            }
        }
    }

    @KafkaHandler(isDefault = true)
    public void handleOtherEvent(Object bookingEvent) {

    }
}
