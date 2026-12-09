package com.kaloyan.catalog.api;

import com.kaloyan.catalog.service.VenueNotFoundException;
import com.kaloyan.catalog.service.VenueService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/venues")
public class VenueController {
    private final VenueService venueService;

    public VenueController(VenueService venueService) {
        this.venueService = venueService;}

    @GetMapping
    public List<VenueResponse> getAll(){
        return venueService.getAllVenues();
    }

    @GetMapping("/{id}")
    public VenueResponse getById(@PathVariable Long id){
        return venueService.getVenueById(id)
                .orElseThrow(() -> new VenueNotFoundException(id));
    }
    @PostMapping
    ResponseEntity<VenueResponse> createVenue(@Validated @RequestBody CreateVenueRequest createVenueRequest){
        VenueResponse created = venueService.createVenue(createVenueRequest);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);

    }
}
