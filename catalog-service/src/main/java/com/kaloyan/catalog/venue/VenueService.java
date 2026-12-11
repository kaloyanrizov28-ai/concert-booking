package com.kaloyan.catalog.venue;

import com.kaloyan.catalog.venue.dto.CreateVenueRequest;
import com.kaloyan.catalog.venue.dto.VenueResponse;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

@Service
public class VenueService {

    private static final Map<Long, VenueResponse> venues = new ConcurrentHashMap<>();
    private static final AtomicLong nextVenueId = new AtomicLong(0);

    public List<VenueResponse> getAllVenues() {
        return new ArrayList<>(venues.values());
    }
    public Optional<VenueResponse> getVenueById(long venueId) {
        return Optional.ofNullable(venues.get(venueId));
    }


    public static VenueResponse createVenue(CreateVenueRequest request) {
        Long venueId = nextVenueId.getAndIncrement();
        Integer totalSeats = request.rows() * request.seatsPerRow();
        VenueResponse createdVenue = new VenueResponse(
                venueId,
                request.name(),
                request.city(),
                request.rows(),
                request.seatsPerRow(),
                totalSeats
        );

        venues.put(venueId, createdVenue);
        return createdVenue;
    }

}
