package com.kaloyan.catalog.concert.dto;

import jakarta.validation.constraints.*;

import java.math.BigDecimal;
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
        Long venueId,

        @NotNull(message = "Ticket price is required")
        @DecimalMin(value = "0.01", message = "Ticket price must be positive")
        @Digits(integer = 8, fraction = 2, message = "Ticket price can have at most 2 decimals")
        BigDecimal ticketPrice
) {}
