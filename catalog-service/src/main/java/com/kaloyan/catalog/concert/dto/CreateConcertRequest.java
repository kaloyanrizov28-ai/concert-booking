package com.kaloyan.catalog.concert.dto;

import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record CreateConcertRequest(
        @NotBlank(message = "Name is required")
        @Size(max = 100, message = "Name must be at most 100 characters")
        String name,

        @NotBlank(message = "Artist is required")
        @Size(max = 100, message = "Artist must be at most 100 characters")
        String artist,

        @NotNull(message = "Date is required")
        @Future(message = "Date must be in the future")
        LocalDate date,

        @NotNull(message = "Venue is required")
        Long venueId
) {}
