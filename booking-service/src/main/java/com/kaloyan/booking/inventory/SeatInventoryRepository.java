package com.kaloyan.booking.inventory;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SeatInventoryRepository extends JpaRepository<SeatInventory, Long> {
    boolean existsByConcertId(Long concertId);
    List<SeatInventory> findByBookingId(Long bookingId);

}
