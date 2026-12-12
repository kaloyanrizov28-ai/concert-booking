package com.kaloyan.catalog.concert.dto;

import com.kaloyan.catalog.venue.Venue;

import java.time.LocalDate;

public record ConcertResponse(
        long id,
        String name,
        String artist,
        LocalDate date,
        long venueId,
        String venueName
) {
}
