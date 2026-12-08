package com.kaloyan.catalog.api;

import java.time.LocalDate;

public record CreateConcertRequest(
        String name,
        String artist,
        LocalDate date
) {
}
