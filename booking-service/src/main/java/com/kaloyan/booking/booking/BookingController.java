package com.kaloyan.booking.booking;


import com.kaloyan.booking.booking.dto.BookingResponse;
import com.kaloyan.booking.booking.dto.CreateBookingRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/booking")
public class BookingController {
    private final BookingService bookingService;
    public BookingController(BookingService bookingService) {
        this.bookingService = bookingService;
    }
    
    @PostMapping
    public ResponseEntity<BookingResponse> createBooking(@Valid @RequestBody CreateBookingRequest createBookingRequest) {
        return  ResponseEntity.ok(this.bookingService.createBooking(createBookingRequest));
    }
    
    @GetMapping("/{id}")
    public BookingResponse getBooking(@PathVariable long id) {
        return bookingService.getBookingById(id);
    }
}
