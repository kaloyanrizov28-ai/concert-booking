package com.kaloyan.catalog.venue;

import com.kaloyan.catalog.venue.dto.CreateVenueRequest;
import com.kaloyan.catalog.venue.dto.VenueResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Service
public class VenueService {

    private final VenueRepository venueRepository;

    public VenueService(VenueRepository venueRepository) {
        this.venueRepository = venueRepository;
    }

    @Transactional(readOnly = true)
    public List<VenueResponse> getAllVenues() {
        return venueRepository.findAll().stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public Optional<VenueResponse> getVenueById(Long venueId) {
        return venueRepository.findById(venueId).map(this::toResponse);
    }

    @Transactional
    public VenueResponse createVenue(CreateVenueRequest request) {
        Venue venue = new Venue(
                request.name(),
                request.city(),
                request.rows(),
                request.seatsPerRow()
        );
        Venue savedVenue = venueRepository.save(venue);
        return toResponse(savedVenue);
    }

    private VenueResponse toResponse(Venue venue) {
        return new VenueResponse(
                venue.getId(),
                venue.getName(),
                venue.getCity(),
                venue.getRowCount(),
                venue.getSeatsPerRow(),
                venue.getTotalSeats()
        );
    }

}
