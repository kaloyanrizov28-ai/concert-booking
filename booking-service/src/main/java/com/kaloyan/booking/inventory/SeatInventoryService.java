package com.kaloyan.booking.inventory;

import com.kaloyan.events.catalog.ConcertCreated;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class SeatInventoryService {

    private static final Logger log = LoggerFactory.getLogger(SeatInventoryService.class);

    private final SeatInventoryRepository seatInventoryRepository;

    public SeatInventoryService(SeatInventoryRepository seatInventoryRepository) {
        this.seatInventoryRepository = seatInventoryRepository;
    }

    @Transactional
    public void addSeatsForConcert(ConcertCreated event) {
        if (seatInventoryRepository.existsByConcertId(event.concertId())) {
            log.info("Seats for concert {} already exist, skipping duplicate event {}",
                    event.concertId(), event.eventId());
            return;
        }

        List<SeatInventory> seats = event.seats().stream()
                .map(seat -> SeatInventory.available(
                        seat.seatId(), event.concertId(), seat.row(), seat.number(), seat.price()))
                .toList();

        seatInventoryRepository.saveAll(seats);
        log.info("Added {} seats for concert {}", seats.size(), event.concertId());
    }
}
