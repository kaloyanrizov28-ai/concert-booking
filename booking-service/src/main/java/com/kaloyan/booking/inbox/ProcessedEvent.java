package com.kaloyan.booking.inbox;

import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

/** Marks a consumed Kafka event, so a redelivery of it can be skipped. */
@Entity
@Table(name = "processed_event")
public class ProcessedEvent {
    @Id
    private UUID eventId;

    @Column(nullable = false)
    private Instant processedAt;

    protected ProcessedEvent() {

    }

    public UUID getEventId() {
        return eventId;
    }

    public Instant getProcessedAt() {
        return processedAt;
    }
}
