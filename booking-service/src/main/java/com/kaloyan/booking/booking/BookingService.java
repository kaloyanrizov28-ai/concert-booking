package com.kaloyan.booking.booking;


import com.kaloyan.booking.booking.dto.BookingResponse;
import com.kaloyan.booking.booking.dto.CreateBookingRequest;
import com.kaloyan.booking.inbox.ProcessedEventRepository;
import com.kaloyan.booking.inventory.SeatInventory;
import com.kaloyan.booking.inventory.SeatInventoryRepository;
import com.kaloyan.booking.inventory.SeatNotFoundException;
import com.kaloyan.events.booking.*;
import com.kaloyan.events.payment.PaymentFailed;
import com.kaloyan.events.payment.PaymentSessionCreated;
import com.kaloyan.events.payment.PaymentSucceeded;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class BookingService {
    private static final Logger log = LoggerFactory.getLogger(BookingService.class);

    private final BookingRepository bookingRepository;
    private final SeatInventoryRepository seatInventoryRepository;
    private final ProcessedEventRepository processedEventRepository;
    private final Clock clock;
    private final Duration holdDuration;
    private final ApplicationEventPublisher applicationEventPublisher;


    public BookingService(
            BookingRepository bookingRepository,
            SeatInventoryRepository seatInventoryRepository,
            ProcessedEventRepository processedEventRepository,
            Clock clock,
            @Value("${booking.hold-duration}") Duration holdDuration,
            ApplicationEventPublisher applicationEventPublisher
    ){
        this.bookingRepository = bookingRepository;
        this.seatInventoryRepository = seatInventoryRepository;
        this.processedEventRepository = processedEventRepository;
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

        applicationEventPublisher.publishEvent(BookingExpired.of(booking.getId(),booking.getConcertId()));

        seatInventoryRepository.findByBookingId(id).forEach(SeatInventory::release);
    }


    @Transactional
    public void handlePaymentSucceeded(PaymentSucceeded paymentSucceeded){
        if(isAlreadyProcessed(paymentSucceeded.eventID())){
            return;
        }
        Booking booking = bookingRepository.findById(paymentSucceeded.bookingId()).orElse(null);
        if(booking == null){
            log.error("PaymentSucceeded for unknown booking {} (payment {}, eventId={}), skipping",
                    paymentSucceeded.bookingId(), paymentSucceeded.paymentReference(), paymentSucceeded.eventID());
            return;
        }
        if(booking.getBookingStatus() == BookingStatus.EXPIRED){
            log.warn("Booking {} was paid after its hold expired (payment {}), cancelling; the payment needs a refund",
                    booking.getId(), paymentSucceeded.paymentReference());
            applicationEventPublisher.publishEvent(BookingCanceled.of(booking.getId(), booking.getConcertId(), booking.getCustomerEmail(), CancellationReason.PAID_AFTER_EXPIRY));
            return;
        }
        if(booking.getBookingStatus() != BookingStatus.PENDING){
            log.info("Ignoring PaymentSucceeded for booking {}: already {} (eventId={})",
                    booking.getId(), booking.getBookingStatus(), paymentSucceeded.eventID());
            return;
        }
        booking.confirm();
        List<SeatInventory> seats = seatInventoryRepository.findByBookingId(booking.getId());
        seats.forEach(SeatInventory::sell);
        applicationEventPublisher.publishEvent(BookingConfirmed.of(booking.getId(),booking.getConcertId(),seats.stream().map(SeatInventory::getSeatId).toList(),booking.getCustomerEmail(), booking.getPrice()));
    }

    @Transactional
    public void handlePaymentFailed(PaymentFailed paymentFailed){
        if(isAlreadyProcessed(paymentFailed.eventId())){
            return;
        }
        Booking booking = bookingRepository.findById(paymentFailed.bookingId()).orElse(null);
        if(booking == null){
            log.error("PaymentFailed for unknown booking {} (eventId={}), skipping",
                    paymentFailed.bookingId(), paymentFailed.eventId());
            return;
        }

        if(booking.getBookingStatus() != BookingStatus.PENDING){
            log.info("Ignoring PaymentFailed for booking {}: already {} (eventId={})",
                    booking.getId(), booking.getBookingStatus(), paymentFailed.eventId());
            return;
        }

        log.info("Payment failed for booking {} ({}), cancelling and releasing seats",
                booking.getId(), paymentFailed.reason());
        booking.cancel();

        List<SeatInventory> seats = seatInventoryRepository.findByBookingId(booking.getId());

        seats.forEach(SeatInventory::release);

        applicationEventPublisher.publishEvent(BookingCanceled.of(booking.getId(),booking.getConcertId(),booking.getCustomerEmail(), CancellationReason.PAYMENT_FAILED));

    }

    @Transactional
    public void handlePaymentSessionCreated(PaymentSessionCreated sessionCreated){
        if(isAlreadyProcessed(sessionCreated.eventId())){
            return;
        }
        Booking booking = bookingRepository.findById(sessionCreated.bookingId()).orElse(null);
        if(booking == null){
            log.error("PaymentSessionCreated for unknown booking {} (eventId={}), skipping",
                    sessionCreated.bookingId(), sessionCreated.eventId());
            return;
        }
        if(!booking.getHoldExpiresAt().isAfter(sessionCreated.expiresAt())){
            log.warn("Booking {} can be paid until {}, but its hold ends at {}. A late payment would need a refund: "
                            + "booking.hold-duration must be longer than payment.stripe.session-ttl",
                    booking.getId(), sessionCreated.expiresAt(), booking.getHoldExpiresAt());
        }
        booking.openPayment(sessionCreated.checkoutUrl());
    }

    // Joins the caller's transaction: if handling fails, the marker is rolled back and the event can be retried.
    private boolean isAlreadyProcessed(UUID eventId){
        if(processedEventRepository.insertIfAbsent(eventId, clock.instant()) == 1){
            return false;
        }
        log.info("Skipping already processed event {}", eventId);
        return true;
    }

    private BookingResponse toResponse(Booking booking, List<SeatInventory> seats){
        return new BookingResponse(
                booking.getId(),
                booking.getConcertId(),
                booking.getCustomerEmail(),
                booking.getBookingStatus(),
                booking.getPrice(),
                booking.getHoldExpiresAt(),
                seats.stream().map(SeatInventory::getSeatId).sorted().toList(),
                booking.getPaymentUrl()
        );
    }

}
