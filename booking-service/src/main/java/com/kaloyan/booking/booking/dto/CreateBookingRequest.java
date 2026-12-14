package com.kaloyan.booking.booking.dto;

import jakarta.validation.constraints.*;

import java.util.Set;

public record CreateBookingRequest(
        @NotNull(message = "Concert is required")
        Long ConcertId,

        @NotEmpty(message = "At least one seat is required")
        @Size(max = 10,message = "At most 10 tickets can be booked at a time")
        Set<Long> seatIds,

        @NotBlank(message = "Email is required")
        @Email
        String customerEmail
) {
}
