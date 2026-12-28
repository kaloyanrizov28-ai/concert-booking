package com.kaloyan.booking.booking;


import com.kaloyan.booking.inventory.SeatInventoryRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;

@Component
public class BookingExpiryJob {
    private static final Logger log = LoggerFactory.getLogger(BookingExpiryJob.class);

    private final BookingService bookingService;
    private final Clock clock;

    public BookingExpiryJob(BookingService bookingService, Clock clock) {
        this.bookingService = bookingService;
        this.clock = clock;
    }


    @Scheduled(fixedDelayString = "${booking.expiry-interval}")
    public void bookingExpiry() {
        Instant now = clock.instant();
        for(Long bookingId : bookingService.findOverdueBookingIds(now)){
            try {
                bookingService.expireBooking(bookingId,now);
                log.info("Booking {} has expired, seats released", bookingId);
            } catch (OptimisticLockingFailureException e) {
                log.info("Booking {} has changed concurrently, will recheck on the next run", bookingId);
            }
        }
    }
}
