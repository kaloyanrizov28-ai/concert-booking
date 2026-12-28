package com.kaloyan.booking.booking;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;

@Entity
public class Booking {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false)
    private Long concertId;
    @Column(nullable = false)
    private String customerEmail;
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private BookingStatus bookingStatus;
    @Column(name = "total_price", nullable = false, precision = 10, scale = 2)
    private BigDecimal price;
    @Column(nullable = false)
    private Instant createdAt;
    @Column(nullable = false)
    private Instant holdExpiresAt;
    @Column(length = 2048)
    private String paymentUrl;
    @Version
    private Long version;


    protected Booking() {

    }

    private Booking(Long concertId, String customerEmail, BigDecimal price, Instant createdAt, Instant holdExpiresAt) {
        this.concertId = concertId;
        this.customerEmail = customerEmail;
        this.price = price;
        this.createdAt = createdAt;
        this.holdExpiresAt = holdExpiresAt;
        this.bookingStatus = BookingStatus.PENDING;
    }

    public static Booking create(Long concertId, String customerEmail, BigDecimal price, Instant now, Duration duration) {
        return new Booking(concertId,customerEmail,price,now, now.plus(duration));
    }

    public boolean isExpired(Instant now) {
        return now.isAfter(holdExpiresAt);
    }

    public void expire(Instant now) {
        if(bookingStatus != BookingStatus.PENDING ) {
            throw new IllegalStateException("Only PENDING Bookings can be expired");
        }
        if(!isExpired(now)) {
            throw new IllegalStateException("Booking is not expired");
        }
        this.bookingStatus = BookingStatus.EXPIRED;
    }

    public void confirm() {
        if(bookingStatus != BookingStatus.PENDING) {
            throw new IllegalStateException("Only PENDING Bookings can be confirmed");
        }
        this.bookingStatus = BookingStatus.CONFIRMED;
    }
    public void cancel() {
        if(bookingStatus != BookingStatus.PENDING) {
            throw new IllegalStateException("Only PENDING Bookings can be cancelled");
        }
        this.bookingStatus = BookingStatus.CANCELLED;
    }
    public void openPayment(String paymentUrl) {
        this.paymentUrl = paymentUrl;
    }
    public long getId() {
        return id;
    }
    public Long getConcertId() {
        return concertId;
    }
    public String getCustomerEmail() {
        return customerEmail;
    }
    public BigDecimal getPrice() {
        return price;
    }
    public Instant getCreatedAt() {
        return createdAt;
    }
    public Instant getHoldExpiresAt() {
        return holdExpiresAt;
    }
    public String getPaymentUrl() {
        return paymentUrl;
    }
    public BookingStatus getBookingStatus() {
        return bookingStatus;
    }

}
