package com.kaloyan.events.catalog;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record ConcertCreated(
        UUID eventId,
        Instant occurredAt,
        Long concertId,
        String name,
        String artist,
        LocalDate date,
        Long venueId,
        List<SeatInfo> seats
) {
    public static ConcertCreated of(Long concertId, String name, String artist,
                                    LocalDate date, Long venueId, List<SeatInfo> seats) {
        return new ConcertCreated(UUID.randomUUID(), Instant.now(),
                concertId, name, artist, date, venueId, seats);
    }
}