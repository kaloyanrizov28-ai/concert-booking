package com.kaloyan.catalog.api;

import java.time.LocalDate;

public record ConcertResponse(
        long id,
        String name,
        String artist,
        LocalDate date
) {
}
