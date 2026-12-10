package com.kaloyan.catalog.concert.dto;

import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record CreateConcertRequest(
        @NotBlank(message = "Name is required")
        @Size(max = 100, message = "Name must be at most 100 chars")
        String name,
        @NotBlank(message = "Artis is required")
        @Size(max = 50, message = "Artist must be at most 50 chars")
        String artist,
        @NotNull(message = "Date is required")
        @Future(message = "Date should be in the future")
        LocalDate date
) {
}
