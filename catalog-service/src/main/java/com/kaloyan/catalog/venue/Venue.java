package com.kaloyan.catalog.venue;


import jakarta.persistence.*;

@Entity
public class Venue {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(nullable = false, length = 100)
    private String city;

    @Column(name = "row_count", nullable = false)
    private Integer rowCount;

    @Column(name = "seats_per_row", nullable = false)
    private Integer seatsPerRow;

    protected Venue() {

    }

    public Venue(String name, String city, Integer rowCount, Integer seatsPerRow) {
        this.name = name;
        this.city = city;
        this.rowCount = rowCount;
        this.seatsPerRow = seatsPerRow;
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getCity() {
        return city;
    }

    public Integer getRowCount() {
        return rowCount;
    }

    public Integer getSeatsPerRow() {
        return seatsPerRow;
    }
    public int getTotalSeats() {
        return rowCount * seatsPerRow;
    }

}
