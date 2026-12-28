package com.kaloyan.booking.booking;

import com.kaloyan.booking.booking.dto.BookingResponse;
import com.kaloyan.booking.inventory.SeatAlreadyTakenException;
import com.kaloyan.booking.inventory.SeatInventory;
import com.kaloyan.booking.inventory.SeatNotFoundException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(BookingController.class)
class BookingControllerTest {

    private static final Instant EXPIRES = Instant.parse("2027-07-01T10:05:00Z");

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private BookingService bookingService;

    private static BookingResponse response() {
        return new BookingResponse(100L, 7L, "fan@example.com", BookingStatus.PENDING,
                new BigDecimal("125.50"), EXPIRES, List.of(1L, 2L), "https://checkout.stripe.com/c/pay/cs_1");
    }

    private static String body(String concertId, String seatIds, String email) {
        return """
                {"ConcertId": %s, "seatIds": %s, "customerEmail": %s}
                """.formatted(concertId, seatIds, email);
    }

    @Test
    void createBooking_validRequest_Returns200() throws Exception {
        when(bookingService.createBooking(any())).thenReturn(response());

        mockMvc.perform(post("/booking")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("7", "[1, 2]", "\"fan@example.com\"")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(100))
                .andExpect(jsonPath("$.concertId").value(7))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.price").value(125.50))
                .andExpect(jsonPath("$.seatIds[0]").value(1))
                .andExpect(jsonPath("$.seatIds[1]").value(2));
    }

    @Test
    void createBooking_missingConcertId_Returns400() throws Exception {
        mockMvc.perform(post("/booking")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("null", "[1]", "\"fan@example.com\"")))
                .andExpect(status().isBadRequest());

        verify(bookingService, never()).createBooking(any());
    }

    @Test
    void createBooking_noSeats_Returns400() throws Exception {
        mockMvc.perform(post("/booking")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("7", "[]", "\"fan@example.com\"")))
                .andExpect(status().isBadRequest());

        verify(bookingService, never()).createBooking(any());
    }

    @Test
    void createBooking_moreThanTenSeats_Returns400() throws Exception {
        mockMvc.perform(post("/booking")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("7", "[1,2,3,4,5,6,7,8,9,10,11]", "\"fan@example.com\"")))
                .andExpect(status().isBadRequest());

        verify(bookingService, never()).createBooking(any());
    }

    @Test
    void createBooking_invalidEmail_Returns400() throws Exception {
        mockMvc.perform(post("/booking")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("7", "[1]", "\"not-an-email\"")))
                .andExpect(status().isBadRequest());

        verify(bookingService, never()).createBooking(any());
    }

    @Test
    void createBooking_unknownSeat_Returns404() throws Exception {
        when(bookingService.createBooking(any())).thenThrow(new SeatNotFoundException(List.of(3L)));

        mockMvc.perform(post("/booking")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("7", "[3]", "\"fan@example.com\"")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Seat not found"))
                .andExpect(jsonPath("$.detail").value("Seats not found: [3]"));
    }

    @Test
    void createBooking_seatTaken_Returns409() throws Exception {
        when(bookingService.createBooking(any())).thenThrow(new SeatAlreadyTakenException(1L));

        mockMvc.perform(post("/booking")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("7", "[1]", "\"fan@example.com\"")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Seat already taken"))
                .andExpect(jsonPath("$.detail").value("Seat 1 is already taken"));
    }

    @Test
    void createBooking_concurrentModification_Returns409() throws Exception {
        when(bookingService.createBooking(any()))
                .thenThrow(new ObjectOptimisticLockingFailureException(SeatInventory.class, 1L));

        mockMvc.perform(post("/booking")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("7", "[1]", "\"fan@example.com\"")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Seat already taken"));
    }

    @Test
    void getBooking_existing_Returns200() throws Exception {
        when(bookingService.getBookingById(100L)).thenReturn(response());

        mockMvc.perform(get("/booking/100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(100))
                .andExpect(jsonPath("$.customerEmail").value("fan@example.com"))
                .andExpect(jsonPath("$.paymentUrl").value("https://checkout.stripe.com/c/pay/cs_1"));
    }

    @Test
    void getBooking_missing_Returns404() throws Exception {
        when(bookingService.getBookingById(99L)).thenThrow(new BookingNotFoundException(99L));

        mockMvc.perform(get("/booking/99"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Booking not found"))
                .andExpect(jsonPath("$.detail").value("Booking 99 not found"));
    }
}
