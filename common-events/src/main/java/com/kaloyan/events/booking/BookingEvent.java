package com.kaloyan.events.booking;

import com.kaloyan.events.Topics;

import java.time.Instant;
import java.util.UUID;

/**
 * Outcome of a booking, published to {@link Topics#BOOKING_EVENTS}.
 * Sealed so consumers can switch over every case exhaustively.
 */
public sealed interface BookingEvent permits BookingConfirmed, BookingCanceled, BookingExpired {

    UUID eventId();

    Instant occurredAt();

    Long bookingId();

    Long concertId();
}
