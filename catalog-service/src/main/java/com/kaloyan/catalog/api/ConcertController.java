package com.kaloyan.catalog.api;

import com.kaloyan.catalog.service.ConcertNotFoundException;
import com.kaloyan.catalog.service.ConcertService;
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
}
