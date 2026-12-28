package com.kaloyan.booking.integration;

import com.kaloyan.booking.booking.BookingStatus;
import com.kaloyan.booking.inventory.SeatStatus;
import com.kaloyan.events.Topics;
import com.kaloyan.events.booking.BookingCanceled;
import com.kaloyan.events.booking.BookingConfirmed;
import com.kaloyan.events.booking.BookingExpired;
import com.kaloyan.events.booking.BookingRequested;
import com.kaloyan.events.booking.CancellationReason;
import com.kaloyan.events.payment.PaymentFailed;
import com.kaloyan.events.payment.PaymentSessionCreated;
import com.kaloyan.events.payment.PaymentSucceeded;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The life of a booking, driven by the events that the other services publish. */
class BookingFlowIntegrationTest extends AbstractKafkaIntegrationTest {

    private static final BigDecimal TOTAL = SEAT_PRICE.multiply(BigDecimal.TWO);

    @Test
    void concertCreated_addsAvailableSeats() {
        TestConcert concert = givenConcert();

        assertSeatsReleased(concert);
        assertThat(seatRepository.findAllById(concert.seatIds()))
                .allSatisfy(seat -> assertThat(seat.getPrice()).isEqualByComparingTo(SEAT_PRICE));
    }

    @Test
    void paymentSucceeded_confirmsBookingAndSellsSeats() throws Exception {
        TestConcert concert = givenConcert();
        long bookingId = bookSeats(concert);

        assertBooking(bookingId, BookingStatus.PENDING);
        assertSeats(concert, SeatStatus.HELD);
        assertThat(outboxEvents(bookingId, BookingRequested.class)).singleElement().satisfies(event -> {
            assertThat(event.seatsIds()).containsExactlyInAnyOrderElementsOf(concert.seatIds());
            assertThat(event.amount()).isEqualByComparingTo(TOTAL);
        });

        publish(Topics.PAYMENT_EVENTS, bookingId, PaymentSucceeded.of(bookingId, TOTAL, "PAY-1"));

        eventually().untilAsserted(() -> {
            assertBooking(bookingId, BookingStatus.CONFIRMED);
            assertSeats(concert, SeatStatus.SOLD);
            assertThat(outboxEvents(bookingId, BookingConfirmed.class)).hasSize(1);
        });
    }

    @Test
    void paymentSessionCreated_isReturnedAsPaymentUrlAndKeepsTheBookingPending() throws Exception {
        TestConcert concert = givenConcert();
        long bookingId = bookSeats(concert);
        String url = "https://checkout.stripe.com/c/pay/cs_test_" + "x".repeat(400);
        PaymentSessionCreated event = PaymentSessionCreated.of(bookingId, url, Instant.now().plusSeconds(1));

        publish(Topics.PAYMENT_EVENTS, bookingId, event);
        publish(Topics.PAYMENT_EVENTS, bookingId, event);

        eventually().untilAsserted(() -> mockMvc.perform(get("/booking/" + bookingId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentUrl").value(url))
                .andExpect(jsonPath("$.status").value("PENDING")));
        assertSeats(concert, SeatStatus.HELD);

        // Same key, so by now the duplicate was handled too. The booking continues as usual.
        publish(Topics.PAYMENT_EVENTS, bookingId, PaymentSucceeded.of(bookingId, TOTAL, "pi_1"));
        eventually().untilAsserted(() -> assertBooking(bookingId, BookingStatus.CONFIRMED));
        assertThat(processedEventRepository.findAll())
                .filteredOn(row -> row.getEventId().equals(event.eventId())).hasSize(1);
    }

    @Test
    void paymentFailed_cancelsBookingAndReleasesSeats() throws Exception {
        TestConcert concert = givenConcert();
        long bookingId = bookSeats(concert);

        publish(Topics.PAYMENT_EVENTS, bookingId, PaymentFailed.of(bookingId, "Card declined"));

        eventually().untilAsserted(() -> {
            assertBooking(bookingId, BookingStatus.CANCELLED);
            assertSeatsReleased(concert);
            assertThat(outboxEvents(bookingId, BookingCanceled.class)).singleElement()
                    .satisfies(event -> assertThat(event.reason()).isEqualTo(CancellationReason.PAYMENT_FAILED));
        });
    }

    @Test
    void holdRunsOut_expiresBookingAndReleasesSeats() throws Exception {
        TestConcert concert = givenConcert();
        long bookingId = bookSeats(concert);
        assertSeats(concert, SeatStatus.HELD);

        awaitExpiry(bookingId);

        assertSeatsReleased(concert);
        assertThat(outboxEvents(bookingId, BookingExpired.class)).hasSize(1);
    }

    @Test
    void paymentSucceededAfterExpiry_keepsBookingExpiredAndCancels() throws Exception {
        TestConcert concert = givenConcert();
        long bookingId = bookSeats(concert);
        awaitExpiry(bookingId);

        publish(Topics.PAYMENT_EVENTS, bookingId, PaymentSucceeded.of(bookingId, TOTAL, "PAY-LATE"));

        eventually().untilAsserted(() ->
                assertThat(outboxEvents(bookingId, BookingCanceled.class)).singleElement()
                        .satisfies(event -> assertThat(event.reason()).isEqualTo(CancellationReason.PAID_AFTER_EXPIRY)));
        assertBooking(bookingId, BookingStatus.EXPIRED);
        assertSeatsReleased(concert);
        assertThat(outboxEvents(bookingId, BookingConfirmed.class)).isEmpty();
    }
}
