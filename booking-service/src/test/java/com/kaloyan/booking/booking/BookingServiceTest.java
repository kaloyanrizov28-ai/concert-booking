package com.kaloyan.booking.booking;

import com.kaloyan.booking.booking.dto.BookingResponse;
import com.kaloyan.booking.booking.dto.CreateBookingRequest;
import com.kaloyan.booking.inbox.ProcessedEventRepository;
import com.kaloyan.booking.inventory.SeatAlreadyTakenException;
import com.kaloyan.booking.inventory.SeatInventory;
import com.kaloyan.booking.inventory.SeatInventoryRepository;
import com.kaloyan.booking.inventory.SeatNotFoundException;
import com.kaloyan.booking.inventory.SeatStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BookingServiceTest {

    private static final Instant NOW = Instant.parse("2027-07-01T10:00:00Z");
    private static final Duration HOLD = Duration.ofMinutes(5);
    private static final Long CONCERT_ID = 7L;
    private static final String EMAIL = "fan@example.com";

    @Mock
    private BookingRepository bookingRepository;

    @Mock
    private SeatInventoryRepository seatInventoryRepository;

    @Mock
    private ProcessedEventRepository processedEventRepository;

    @Captor
    private ArgumentCaptor<Booking> bookingCaptor;

    private BookingService bookingService;

    @Mock
    private ApplicationEventPublisher applicationEventPublisher;

    @BeforeEach
    void setUp() {
        // Built by hand: Clock and Duration are values, not mocks.
        bookingService = new BookingService(
                bookingRepository,
                seatInventoryRepository,
                processedEventRepository,
                Clock.fixed(NOW, ZoneOffset.UTC),
                HOLD,
                applicationEventPublisher

        );
    }

    private static SeatInventory seat(Long seatId, String price) {
        return SeatInventory.available(seatId, CONCERT_ID, 1, seatId.intValue(), new BigDecimal(price));
    }

    // The database assigns ids; in a unit test we simulate that with reflection.
    private static Booking withId(Booking booking, Long id) {
        ReflectionTestUtils.setField(booking, "id", id);
        return booking;
    }

    @Test
    void createBooking_availableSeats_savesPendingBookingAndHoldsSeats() {
        SeatInventory s1 = seat(1L, "50.00");
        SeatInventory s2 = seat(2L, "75.50");
        when(seatInventoryRepository.findAllById(Set.of(1L, 2L))).thenReturn(List.of(s2, s1));
        when(bookingRepository.save(any(Booking.class))).thenAnswer(inv -> withId(inv.getArgument(0), 100L));

        BookingResponse response = bookingService.createBooking(
                new CreateBookingRequest(CONCERT_ID, Set.of(1L, 2L), EMAIL));

        verify(bookingRepository).save(bookingCaptor.capture());
        Booking saved = bookingCaptor.getValue();
        assertThat(saved.getConcertId()).isEqualTo(CONCERT_ID);
        assertThat(saved.getCustomerEmail()).isEqualTo(EMAIL);
        assertThat(saved.getBookingStatus()).isEqualTo(BookingStatus.PENDING);
        assertThat(saved.getPrice()).isEqualByComparingTo("125.50");
        assertThat(saved.getCreatedAt()).isEqualTo(NOW);
        assertThat(saved.getHoldExpiresAt()).isEqualTo(NOW.plus(HOLD));

        assertThat(s1.getStatus()).isEqualTo(SeatStatus.HELD);
        assertThat(s1.getBookingId()).isEqualTo(100L);
        assertThat(s2.getStatus()).isEqualTo(SeatStatus.HELD);
        assertThat(s2.getBookingId()).isEqualTo(100L);

        assertThat(response.id()).isEqualTo(100L);
        assertThat(response.concertId()).isEqualTo(CONCERT_ID);
        assertThat(response.customerEmail()).isEqualTo(EMAIL);
        assertThat(response.status()).isEqualTo(BookingStatus.PENDING);
        assertThat(response.price()).isEqualByComparingTo("125.50");
        assertThat(response.holdExpiresAt()).isEqualTo(NOW.plus(HOLD));
        assertThat(response.seatIds()).containsExactly(1L, 2L);
    }

    @Test
    void createBooking_unknownSeats_throwsSeatNotFoundWithMissingIds() {
        when(seatInventoryRepository.findAllById(Set.of(1L, 2L, 3L))).thenReturn(List.of(seat(2L, "50.00")));

        assertThatThrownBy(() -> bookingService.createBooking(
                new CreateBookingRequest(CONCERT_ID, Set.of(1L, 2L, 3L), EMAIL)))
                .isInstanceOf(SeatNotFoundException.class)
                .hasMessage("Seats not found: [1, 3]");

        verify(bookingRepository, never()).save(any());
    }

    @Test
    void createBooking_seatAlreadyHeld_throwsSeatAlreadyTaken() {
        SeatInventory taken = seat(1L, "50.00");
        taken.hold(99L);
        when(seatInventoryRepository.findAllById(Set.of(1L))).thenReturn(List.of(taken));
        when(bookingRepository.save(any(Booking.class))).thenAnswer(inv -> withId(inv.getArgument(0), 100L));

        assertThatThrownBy(() -> bookingService.createBooking(
                new CreateBookingRequest(CONCERT_ID, Set.of(1L), EMAIL)))
                .isInstanceOf(SeatAlreadyTakenException.class)
                .hasMessage("Seat 1 is already taken");

        // The seat keeps its original hold; the transaction rollback discards the new booking.
        assertThat(taken.getBookingId()).isEqualTo(99L);
    }

    @Test
    void getBookingById_existing_returnsBookingWithSortedSeatIds() {
        Booking booking = withId(Booking.create(CONCERT_ID, EMAIL, new BigDecimal("100.00"), NOW, HOLD), 100L);
        SeatInventory s3 = seat(3L, "50.00");
        SeatInventory s1 = seat(1L, "50.00");
        s3.hold(100L);
        s1.hold(100L);
        when(bookingRepository.findById(100L)).thenReturn(Optional.of(booking));
        when(seatInventoryRepository.findByBookingId(100L)).thenReturn(List.of(s3, s1));

        BookingResponse response = bookingService.getBookingById(100L);

        assertThat(response.id()).isEqualTo(100L);
        assertThat(response.status()).isEqualTo(BookingStatus.PENDING);
        assertThat(response.price()).isEqualByComparingTo("100.00");
        assertThat(response.seatIds()).containsExactly(1L, 3L);
    }

    @Test
    void getBookingById_missing_throwsBookingNotFound() {
        when(bookingRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> bookingService.getBookingById(99L))
                .isInstanceOf(BookingNotFoundException.class)
                .hasMessage("Booking 99 not found");
    }

    // --- expiry ---

    private static final Instant AFTER_HOLD = NOW.plus(HOLD).plusSeconds(1);

    @Test
    void findOverdueBookingIds_returnsIdsOfOverduePendingBookings() {
        Booking b1 = withId(Booking.create(CONCERT_ID, EMAIL, new BigDecimal("50.00"), NOW, HOLD), 100L);
        Booking b2 = withId(Booking.create(CONCERT_ID, EMAIL, new BigDecimal("50.00"), NOW, HOLD), 101L);
        when(bookingRepository.findTop100ByBookingStatusAndHoldExpiresAtBeforeOrderByHoldExpiresAtAsc(
                BookingStatus.PENDING, AFTER_HOLD)).thenReturn(List.of(b1, b2));

        assertThat(bookingService.findOverdueBookingIds(AFTER_HOLD)).containsExactly(100L, 101L);
    }

    @Test
    void expireBooking_overduePending_marksExpiredAndReleasesSeats() {
        Booking booking = withId(Booking.create(CONCERT_ID, EMAIL, new BigDecimal("100.00"), NOW, HOLD), 100L);
        SeatInventory s1 = seat(1L, "50.00");
        SeatInventory s2 = seat(2L, "50.00");
        s1.hold(100L);
        s2.hold(100L);
        when(bookingRepository.findById(100L)).thenReturn(Optional.of(booking));
        when(seatInventoryRepository.findByBookingId(100L)).thenReturn(List.of(s1, s2));

        bookingService.expireBooking(100L, AFTER_HOLD);

        assertThat(booking.getBookingStatus()).isEqualTo(BookingStatus.EXPIRED);
        assertThat(s1.getStatus()).isEqualTo(SeatStatus.AVAILABLE);
        assertThat(s1.getBookingId()).isNull();
        assertThat(s2.getStatus()).isEqualTo(SeatStatus.AVAILABLE);
        assertThat(s2.getBookingId()).isNull();
    }

    @Test
    void expireBooking_holdNotOverYet_throwsAndKeepsSeatsHeld() {
        Booking booking = withId(Booking.create(CONCERT_ID, EMAIL, new BigDecimal("50.00"), NOW, HOLD), 100L);
        SeatInventory s1 = seat(1L, "50.00");
        s1.hold(100L);
        when(bookingRepository.findById(100L)).thenReturn(Optional.of(booking));

        assertThatThrownBy(() -> bookingService.expireBooking(100L, NOW.plusSeconds(60)))
                .isInstanceOf(IllegalStateException.class);

        assertThat(booking.getBookingStatus()).isEqualTo(BookingStatus.PENDING);
        assertThat(s1.getStatus()).isEqualTo(SeatStatus.HELD);
        verify(seatInventoryRepository, never()).findByBookingId(any());
    }

    @Test
    void expireBooking_alreadyNotPending_doesNothing() {
        Booking booking = withId(Booking.create(CONCERT_ID, EMAIL, new BigDecimal("50.00"), NOW, HOLD), 100L);
        ReflectionTestUtils.setField(booking, "bookingStatus", BookingStatus.CONFIRMED);
        when(bookingRepository.findById(100L)).thenReturn(Optional.of(booking));

        bookingService.expireBooking(100L, AFTER_HOLD);

        assertThat(booking.getBookingStatus()).isEqualTo(BookingStatus.CONFIRMED);
        verify(seatInventoryRepository, never()).findByBookingId(any());
    }

    @Test
    void expireBooking_missing_throwsBookingNotFound() {
        when(bookingRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> bookingService.expireBooking(99L, AFTER_HOLD))
                .isInstanceOf(BookingNotFoundException.class);
    }
}
