package com.kaloyan.booking.inventory;

public class SeatAlreadyTakenException extends RuntimeException {
    public SeatAlreadyTakenException(Long seatId) {
        super("Seat " + seatId + " is already taken");
    }
}
