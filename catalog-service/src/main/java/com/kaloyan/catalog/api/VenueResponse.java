package com.kaloyan.catalog.api;

public record VenueResponse(
        Long id,
        String name,
        String city,
        Integer rows,
        Integer seatsPerRow,
        Integer totalSeats) {
}
