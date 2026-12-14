package com.kaloyan.booking.booking;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BookingExpiryJobTest {

    private static final Instant NOW = Instant.parse("2030-01-01T10:00:00Z");

    @Mock
    private BookingService bookingService;

    private BookingExpiryJob job;

    @BeforeEach
    void setUp() {
        job = new BookingExpiryJob(bookingService, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void bookingExpiry_expiresEveryOverdueBookingUsingTheClock() {
        when(bookingService.findOverdueBookingIds(NOW)).thenReturn(List.of(1L, 2L, 3L));

        job.bookingExpiry();

        verify(bookingService).expireBooking(1L, NOW);
        verify(bookingService).expireBooking(2L, NOW);
        verify(bookingService).expireBooking(3L, NOW);
    }

    @Test
    void bookingExpiry_optimisticLockOnOneBooking_continuesWithTheRest() {
        when(bookingService.findOverdueBookingIds(NOW)).thenReturn(List.of(1L, 2L));
        doThrow(new ObjectOptimisticLockingFailureException(Booking.class, 1L))
                .when(bookingService).expireBooking(1L, NOW);

        job.bookingExpiry();

        verify(bookingService).expireBooking(2L, NOW);
    }

    @Test
    void bookingExpiry_nothingOverdue_expiresNothing() {
        when(bookingService.findOverdueBookingIds(NOW)).thenReturn(List.of());

        job.bookingExpiry();

        verify(bookingService, never()).expireBooking(any(), any());
    }
}
