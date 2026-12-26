package com.kaloyan.events.catalog;

import java.math.BigDecimal;

public record SeatInfo(Long seatId, Integer row, Integer number, BigDecimal price) {
}
