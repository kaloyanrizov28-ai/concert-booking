package com.kaloyan.catalog.venue.dto;

public record VenueResponse(
        Long id,
        String name,
        String city,
        Integer rows,
        Integer seatsPerRow,
        Integer totalSeats) {
}
