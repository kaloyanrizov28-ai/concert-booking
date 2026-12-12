package com.kaloyan.catalog.concert;

import com.kaloyan.catalog.concert.dto.ConcertResponse;
import com.kaloyan.catalog.concert.dto.CreateConcertRequest;
import com.kaloyan.catalog.concert.dto.SeatResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
@RestController
@RequestMapping("/concerts")


public class ConcertController {
    private final ConcertService concertService;

    public ConcertController(ConcertService concertService) {
        this.concertService = concertService;
    }

    @GetMapping
    public List<ConcertResponse> getAll(){
        return  concertService.findAll();
    }

    @GetMapping("/{id}")
    public ConcertResponse getById(@PathVariable Long id){
        return concertService.findById(id)
                .orElseThrow(() -> new ConcertNotFoundException(id));
    }

    @PostMapping
    public ResponseEntity<ConcertResponse> create(@Valid @RequestBody CreateConcertRequest createConcertRequest){
        ConcertResponse created =  concertService.create(createConcertRequest);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @GetMapping("/{id}/seats")
    public List<SeatResponse> getSeats(@PathVariable Long id){
        return concertService.findAllSeatsByConcertId(id);
    }
}
