package com.kaloyan.booking.booking;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

public interface BookingRepository extends JpaRepository<Booking, Long> {
    List<Booking> findTop100ByBookingStatusAndHoldExpiresAtBeforeOrderByHoldExpiresAtAsc(
            BookingStatus bookingStatus,
            Instant now
    );
}
