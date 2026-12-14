package com.kaloyan.booking.inventory;

import org.springframework.data.jpa.repository.JpaRepository;

public interface SeatInventoryRepository extends JpaRepository<SeatInventory, Long> {
    boolean existsByConcertId(Long concertId);
}
