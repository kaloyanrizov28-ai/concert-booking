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

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Component

@KafkaListener(topics = Topics.BOOKING_EVENTS)
public class BookingEventListener {
    private static final Logger log = LoggerFactory.getLogger(BookingEventListener.class);
    private static final int REMEMBERED_EVENTS = 10_000;

    // This service has no database, so duplicates are only recognised until it restarts.
    private final Set<UUID> handledEventIds = Collections.synchronizedSet(Collections.newSetFromMap(
            new LinkedHashMap<>() {
                @Override
                protected boolean removeEldestEntry(Map.Entry<UUID, Boolean> eldest) {
                    return size() > REMEMBERED_EVENTS;
                }
            }));


    @KafkaHandler
    public void handleBookingEvent(BookingEvent bookingEvent) {
        if (!handledEventIds.add(bookingEvent.eventId())) {
            return;
        }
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
