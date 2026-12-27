package com.kaloyan.booking.outbox;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

@Entity
@Table(name = "outbox_event")
public class OutboxEvent {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long bookingId;

    @Column(nullable = false)
    private String topic;

    @Column(nullable = false)
    private String event_type;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private String payload;

    @Column(nullable = false)
    private Instant createdAt;

    @Column(nullable = true)
    private Instant publishedAt;

    protected OutboxEvent() {

    }

    public OutboxEvent(Long bookingId, String topic, String event_type, String payload, Instant createdAt) {
        this.bookingId = bookingId;
        this.topic = topic;
        this.event_type = event_type;
        this.payload = payload;
        this.createdAt =  createdAt;
    }

    public Long getId() {
        return id;
    }

    public Long getBookingId() {
        return bookingId;
    }

    public String getTopic() {
        return topic;
    }

    public String getEvent_type() {
        return event_type;
    }

    public String getPayload() {
        return payload;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void markAsPublished(Instant publishedAt) {
        this.publishedAt = publishedAt;
    }
}
