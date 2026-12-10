package com.kaloyan.catalog.concert.dto;

import java.time.LocalDate;

public record ConcertResponse(
        long id,
        String name,
        String artist,
        LocalDate date
) {
}
