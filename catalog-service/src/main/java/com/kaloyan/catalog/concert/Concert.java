package com.kaloyan.catalog.concert;

import com.kaloyan.catalog.venue.Venue;
import jakarta.persistence.*;

import java.time.LocalDate;

@Entity
public class Concert {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(nullable = false, length = 100)
    private String artist;

    @Column(name = "concert_date", nullable = false)
    private LocalDate date;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "venue_id", nullable = false)
    private Venue venue;

    protected Concert() {
        // for JPA only
    }

    public Concert(String name, String artist, LocalDate date, Venue venue) {
        this.name = name;
        this.artist = artist;
        this.date = date;
        this.venue = venue;
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public String getArtist() { return artist; }
    public LocalDate getDate() { return date; }
    public Venue getVenue() { return venue; }
}