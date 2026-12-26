package com.kaloyan.booking.inventory;

import jakarta.persistence.*;

import java.math.BigDecimal;

@Entity
@Table(name = "seat_inventory")
public class SeatInventory {
    @Id
    @Column(name = "seat_id")
    private Long seatId;

    @Column(nullable = false)
    private Long concertId;

    @Column(name = "seat_row", nullable = false)
    private Integer row;

    @Column(name = "seat_number", nullable = false)
    private Integer number;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal price;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private SeatStatus status;

    private Long bookingId;

    @Version
    private Long version;

    protected SeatInventory() {

    }

    private SeatInventory(Long seatId, Long concertId, Integer row, Integer number, BigDecimal price) {
        this.seatId = seatId;
        this.concertId = concertId;
        this.row = row;
        this.number = number;
        this.price = price;
        this.status = SeatStatus.AVAILABLE;
    }

    public static SeatInventory available(Long seatId, Long concertId, Integer row,
                                          Integer number, BigDecimal price) {
        return new SeatInventory(seatId, concertId, row, number, price);
    }

    public void hold(Long bookingId) {
        if(this.status != SeatStatus.AVAILABLE) {
            throw new SeatAlreadyTakenException(seatId);
        }
        this.bookingId = bookingId;
        this.status = SeatStatus.HELD;
    }

    public void release() {
        if(this.status != SeatStatus.HELD) {
            throw new IllegalStateException("Cannot release seat that is not held");
        }
        this.status = SeatStatus.AVAILABLE;
        this.bookingId = null;
    }

    public void sell(Long bookingId) {
        if(this.status != SeatStatus.AVAILABLE) {
            throw new SeatAlreadyTakenException(seatId);
        }
        this.status = SeatStatus.SOLD;
    }


    public Long getSeatId() { return seatId; }
    public Long getConcertId() { return concertId; }
    public Integer getRow() { return row; }
    public Integer getNumber() { return number; }
    public BigDecimal getPrice() { return price; }
    public SeatStatus getStatus() { return status; }
    public Long getBookingId() { return bookingId; }
}
