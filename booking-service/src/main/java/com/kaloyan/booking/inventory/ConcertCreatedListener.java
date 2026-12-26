package com.kaloyan.booking.inventory;

import com.kaloyan.events.catalog.ConcertCreated;
import com.kaloyan.events.Topics;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class ConcertCreatedListener {

    private final SeatInventoryService seatInventoryService;

    public ConcertCreatedListener(SeatInventoryService seatInventoryService) {
        this.seatInventoryService = seatInventoryService;
    }

    @KafkaListener(topics = Topics.CATALOG_EVENTS)
    public void onConcertCreated(ConcertCreated event) {
        seatInventoryService.addSeatsForConcert(event);
    }
}
