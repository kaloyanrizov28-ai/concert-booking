package com.kaloyan.booking.inventory;

import java.util.Collection;

public class SeatNotFoundException extends RuntimeException {
    public SeatNotFoundException(Collection<Long> seatIds) {
        super("Seats not found: " + seatIds);
    }
}
