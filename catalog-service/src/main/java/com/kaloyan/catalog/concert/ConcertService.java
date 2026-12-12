package com.kaloyan.catalog.concert;
import java.util.*;

import com.kaloyan.catalog.concert.dto.ConcertResponse;
import com.kaloyan.catalog.concert.dto.CreateConcertRequest;
import com.kaloyan.catalog.venue.Venue;
import com.kaloyan.catalog.venue.VenueNotFoundException;
import com.kaloyan.catalog.venue.VenueRepository;
import com.kaloyan.catalog.venue.VenueService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

@Service
public class ConcertService {

    private final ConcertRepository concertRepository;
    private final  VenueRepository venueRepository;

    public ConcertService(ConcertRepository concertRepository, VenueRepository venueRepository) {
        this.concertRepository = concertRepository;
        this.venueRepository = venueRepository;
    }

    @Transactional
    public ConcertResponse create(CreateConcertRequest request) {
        Venue venue = venueRepository.findById(request.venueId())
                .orElseThrow(() -> new VenueNotFoundException(request.venueId()));

        Concert concert = new Concert(request.name(), request.artist(), request.date(), venue);
        return (toResponse(concertRepository.save(concert)));
    }

    @Transactional
    public Optional<ConcertResponse>findById(Long id) {
        return concertRepository.findByIdWithVenue(id).map(this::toResponse);
    }

    @Transactional
    public List<ConcertResponse> findAll(){
        return concertRepository.findAllWithVenue().stream().map(this::toResponse).toList();
    }


    private ConcertResponse toResponse(Concert concert) {
        return new ConcertResponse(
                concert.getId(),
                concert.getName(),
                concert.getArtist(),
                concert.getDate(),
                concert.getVenue().getId(),
                concert.getVenue().getName()
        );
    }

}

