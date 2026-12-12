package com.kaloyan.catalog.concert;

import jakarta.persistence.*;

import java.math.BigDecimal;

@Entity
public class Seat{
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "concert_id", nullable = false)
    private Concert concert;

    @Column(name = "seat_row", nullable = false)
    private Integer seatRow;

    @Column(name = "seat_number", nullable = false)
    private Integer number;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal price;

    protected Seat() {

    }

    public Seat(Concert concert, Integer row, Integer number, BigDecimal price) {
        this.concert = concert;
        this.seatRow = row;
        this.number = number;
        this.price = price;
    }

    public Long getId() { return id; }
    public Concert getConcert() { return concert; }
    public Integer getRow() { return seatRow; }
    public Integer getNumber() { return number; }
    public BigDecimal getPrice() { return price; }


}
