package com.kaloyan.booking.booking.dto;

import com.kaloyan.booking.booking.BookingStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record BookingResponse(
        Long id,
        Long concertId,
        String customerEmail,
        BookingStatus status,
        BigDecimal price,
        Instant holdExpiresAt,
        List<Long> seatIds,
        String paymentUrl
) {
}
