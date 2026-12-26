package com.kaloyan.notification;

import com.kaloyan.events.catalog.ConcertCreated;
import com.kaloyan.events.Topics;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class ConcertEventsListener {

    private static final Logger log = LoggerFactory.getLogger(ConcertEventsListener.class);

    @KafkaListener(topics = Topics.CATALOG_EVENTS)
    public void onConcertCreated(ConcertCreated event) {
        log.info("New concert announced: '{}' by {} on {} ({} seats) [eventId={}]",
                event.name(),
                event.artist(),
                event.date(),
                event.seats().size(),
                event.eventId());
    }
}
