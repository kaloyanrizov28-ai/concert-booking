package com.kaloyan.booking.inbox;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.UUID;

public interface ProcessedEventRepository extends JpaRepository<ProcessedEvent, UUID> {

    /**
     * Atomically records the event. Must run in the same transaction as the event's effects,
     * so that both are committed or rolled back together.
     *
     * @return 1 if the event is new, 0 if it was already processed
     */
    @Modifying
    @Query(value = """
            INSERT INTO processed_event (event_id, processed_at)
            VALUES (:eventId, :processedAt)
            ON CONFLICT (event_id) DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("eventId") UUID eventId, @Param("processedAt") Instant processedAt);
}
