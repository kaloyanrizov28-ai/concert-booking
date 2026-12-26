package com.kaloyan.booking.booking;


import com.kaloyan.booking.booking.dto.BookingResponse;
import com.kaloyan.booking.booking.dto.CreateBookingRequest;
import com.kaloyan.booking.inventory.SeatInventory;
import com.kaloyan.booking.inventory.SeatInventoryRepository;
import com.kaloyan.booking.inventory.SeatNotFoundException;
import com.kaloyan.events.booking.BookingCanceled;
import com.kaloyan.events.booking.BookingConfirmed;
import com.kaloyan.events.booking.BookingRequested;
import com.kaloyan.events.booking.CancellationReason;
import com.kaloyan.events.payment.PaymentFailed;
import com.kaloyan.events.payment.PaymentSucceeded;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class BookingService {
    private final BookingRepository bookingRepository;
    private final SeatInventoryRepository seatInventoryRepository;
    private final Clock clock;
    private final Duration holdDuration;
    private final ApplicationEventPublisher applicationEventPublisher;


    public BookingService(
            BookingRepository bookingRepository,
            SeatInventoryRepository seatInventoryRepository,
            Clock clock,
            @Value("${booking.hold-duration}") Duration holdDuration,
            ApplicationEventPublisher applicationEventPublisher
    ){
        this.bookingRepository = bookingRepository;
        this.seatInventoryRepository = seatInventoryRepository;
        this.clock = clock;
        this.holdDuration = holdDuration;
        this.applicationEventPublisher = applicationEventPublisher;
    }



    @Transactional
    public BookingResponse createBooking(CreateBookingRequest request){
        Set<Long> requestedIds = new HashSet<>(request.seatIds());
        List<SeatInventory> seats = seatInventoryRepository.findAllById(requestedIds);

        if (seats.size() != requestedIds.size()) {
            Set<Long> foundIds = seats.stream().map(SeatInventory::getSeatId).collect(Collectors.toSet());
            List<Long> missingIds = requestedIds.stream().filter(id -> !foundIds.contains(id)).sorted().toList();
            throw new SeatNotFoundException(missingIds);
        }

        BigDecimal totalPrice = seats.stream().map(SeatInventory::getPrice).reduce(BigDecimal.ZERO, BigDecimal::add);

        Booking booking = bookingRepository.save(Booking.create(
                request.ConcertId(),
                request.customerEmail(),
                totalPrice,
                Instant.now(clock),
                holdDuration
        ));


        seats.forEach(seat -> seat.hold(booking.getId()));

        applicationEventPublisher.publishEvent(BookingRequested.of( //this is done becouse we need to make sure the event is given to kafka after the commit to the db.
                booking.getId(),
                booking.getConcertId(),
                seats.stream().map(SeatInventory::getSeatId).sorted().toList(),
                booking.getCustomerEmail(),
                booking.getPrice()
        ));

        return toResponse(booking,seats);
    }

    @Transactional
    public BookingResponse getBookingById(Long id){
        return bookingRepository.findById(id)
                .map(booking -> toResponse(booking,seatInventoryRepository.findByBookingId(id)))
                .orElseThrow(() -> new BookingNotFoundException(id));
    }


    @Transactional
    public List<Long> findOverdueBookingIds(Instant now){
        return bookingRepository
                .findTop100ByBookingStatusAndHoldExpiresAtBeforeOrderByHoldExpiresAtAsc(BookingStatus.PENDING, now)
                .stream()
                .map(Booking::getId)
                .toList();
    }

    @Transactional
    public void expireBooking(Long id, Instant now){
        Booking booking = bookingRepository.findById(id)
                .orElseThrow(() -> new BookingNotFoundException(id));
        if(booking.getBookingStatus() != BookingStatus.PENDING)
        {
            return;
        }
        booking.expire(now);
        seatInventoryRepository.findByBookingId(id).forEach(SeatInventory::release);
    }

    @Transactional
    public void handlePaymentSucceeded(PaymentSucceeded paymentSucceeded){
        Booking booking = bookingRepository.findById(paymentSucceeded.bookingId())
                .orElseThrow(() -> new BookingNotFoundException(paymentSucceeded.bookingId()));
        if(booking.getBookingStatus() == BookingStatus.EXPIRED){
            applicationEventPublisher.publishEvent(BookingCanceled.of(booking.getId(), booking.getConcertId(), booking.getCustomerEmail(), CancellationReason.PAID_AFTER_EXPIRY));
            return;
        }
        if(booking.getBookingStatus() != BookingStatus.PENDING){
            return;
        }
        booking.confirm();
        List<SeatInventory> seats = seatInventoryRepository.findByBookingId(booking.getId());
        seats.forEach(SeatInventory::sell);
        applicationEventPublisher.publishEvent(BookingConfirmed.of(booking.getId(),booking.getConcertId(),seats.stream().map(SeatInventory::getSeatId).toList(),booking.getCustomerEmail(), booking.getPrice()));
    }

    private BookingResponse toResponse(Booking booking, List<SeatInventory> seats){
        return new BookingResponse(
                booking.getId(),
                booking.getConcertId(),
                booking.getCustomerEmail(),
                booking.getBookingStatus(),
                booking.getPrice(),
                booking.getHoldExpiresAt(),
                seats.stream().map(SeatInventory::getSeatId).sorted().toList()
        );
    }

}
