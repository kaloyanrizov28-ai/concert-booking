package com.kaloyan.catalog.concert;
import java.util.*;

import com.kaloyan.catalog.concert.dto.ConcertResponse;
import com.kaloyan.catalog.concert.dto.CreateConcertRequest;
import com.kaloyan.catalog.concert.dto.SeatResponse;
import com.kaloyan.catalog.venue.Venue;
import com.kaloyan.catalog.venue.VenueNotFoundException;
import com.kaloyan.catalog.venue.VenueRepository;
import com.kaloyan.catalog.venue.VenueService;
import com.kaloyan.events.ConcertCreated;
import com.kaloyan.events.SeatInfo;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

@Service
public class ConcertService {

    private final ConcertRepository concertRepository;
    private final VenueRepository venueRepository;
    private final SeatRepository seatRepository;
    private final ConcertEventPublisher concertEventPublisher;

    public ConcertService(ConcertRepository concertRepository, VenueRepository venueRepository, SeatRepository seatRepository, ConcertEventPublisher concertEventPublisher) {
        this.concertRepository = concertRepository;
        this.venueRepository = venueRepository;
        this.seatRepository = seatRepository;
        this.concertEventPublisher = concertEventPublisher;
    }

    @Transactional
    public ConcertResponse create(CreateConcertRequest request) {
        Venue venue = venueRepository.findById(request.venueId())
                .orElseThrow(() -> new VenueNotFoundException(request.venueId()));

        Concert concert = concertRepository.save(new Concert(request.name(), request.artist(), request.date(), venue));

        List<Seat> seats = new ArrayList<>();

        for(int row = 1; row <= venue.getRowCount(); row++ ){
            for(int number = 1; number <= venue.getSeatsPerRow(); number++ ){
                seats.add(new Seat(concert,row,number,request.ticketPrice()));
            }
        }

        seatRepository.saveAll(seats);

        concertEventPublisher.publish(ConcertCreated.of(
                concert.getId(),
                concert.getName(),
                concert.getArtist(),
                concert.getDate(),
                venue.getId(),
                seats.stream()
                        .map(seat -> new SeatInfo(seat.getId(),seat.getRow(),seat.getNumber(),seat.getPrice()))
                        .toList()
        ));

        return (toResponse(concert));
    }

    @Transactional
    public Optional<ConcertResponse>findById(Long id) {
        return concertRepository.findByIdWithVenue(id).map(this::toResponse);
    }

    @Transactional
    public List<ConcertResponse> findAll(){
        return concertRepository.findAllWithVenue().stream().map(this::toResponse).toList();
    }

    @Transactional
    public List<SeatResponse> findAllSeatsByConcertId(Long concertId){
        if(!concertRepository.existsById(concertId)){
            throw new ConcertNotFoundException(concertId);
        }
        return seatRepository.findByConcertIdOrderBySeatRowAscNumberAsc(concertId).stream()
                .map(seat -> new SeatResponse(seat.getId(),seat.getRow(),seat.getNumber(),seat.getPrice())).toList();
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

