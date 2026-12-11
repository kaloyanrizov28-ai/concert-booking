package com.kaloyan.catalog.venue;

import com.kaloyan.catalog.venue.dto.CreateVenueRequest;
import com.kaloyan.catalog.venue.dto.VenueResponse;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.AssertionsForClassTypes.assertThat;

class VenueServiceTest {
    private final VenueService venueService = new VenueService();
    @Test
    void createVenue_calculatesAllSeats() {
        CreateVenueRequest createVenueRequest = new CreateVenueRequest("Arena Sofia", "Sofia", 20, 30);
        VenueResponse created = VenueService.createVenue(createVenueRequest);

        assertThat(created.totalSeats()).isEqualTo(600);

    }

    @Test
    void createVenue_assignsIncreasingIds() {
        VenueResponse first = VenueService.createVenue(new CreateVenueRequest("Arena Sofia", "Sofia", 20, 30));
        VenueResponse second = VenueService.createVenue(new CreateVenueRequest("Arena Sofia 2", "Sofia", 20, 30));

        assertThat(second.id()).isEqualTo(first.id() + 1);
    }

    @Test
    void findById_unknownId_returnsEmpty() {
        assertThat(venueService.getVenueById(99L)).isEmpty();
    }

}