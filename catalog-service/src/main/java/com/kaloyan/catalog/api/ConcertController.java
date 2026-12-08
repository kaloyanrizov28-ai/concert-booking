package com.kaloyan.catalog.api;

import com.kaloyan.catalog.service.ConcertService;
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
    @GetMapping("/id")
    public ResponseEntity<ConcertResponse> getById(@PathVariable Long id){
        return concertService.findById(id)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PostMapping
    public ResponseEntity<ConcertResponse> create(@RequestBody CreateConcertRequest createConcertRequest){
        ConcertResponse created =  concertService.create(createConcertRequest);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }
}
