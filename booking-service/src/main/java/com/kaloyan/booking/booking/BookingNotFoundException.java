package com.kaloyan.booking.booking;

public class BookingNotFoundException extends RuntimeException {
    public BookingNotFoundException(Long id) {
        super("Booking " + id + " not found");
    }
}
