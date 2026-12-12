package com.kaloyan.catalog.concert.dto;

import java.math.BigDecimal;

public record SeatResponse(
        Long id,
        Integer row,
        Integer seatNumber,
        BigDecimal price
) {
}
