package com.kaloyan.catalog.concert;

import com.kaloyan.catalog.venue.Venue;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SeatRepository extends JpaRepository<Seat,Long> {
    List<Seat> findByConcertIdOrderBySeatRowAscNumberAsc(Long concertId);
}
