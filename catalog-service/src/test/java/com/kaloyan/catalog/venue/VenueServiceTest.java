package com.kaloyan.catalog.venue;

import com.kaloyan.catalog.venue.dto.CreateVenueRequest;
import com.kaloyan.catalog.venue.dto.VenueResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class VenueServiceTest {

    @Mock
    private VenueRepository venueRepository;

    @InjectMocks
    private VenueService venueService;

    // The database assigns ids; in a unit test we simulate that with reflection.
    private static Venue venueWithId(Long id, String name, String city, int rows, int seatsPerRow) {
        Venue venue = new Venue(name, city, rows, seatsPerRow);
        ReflectionTestUtils.setField(venue, "id", id);
        return venue;
    }

    @Test
    void createVenue_savesVenueAndCalculatesTotalSeats() {
        when(venueRepository.save(any(Venue.class)))
                .thenAnswer(invocation -> {
                    Venue toSave = invocation.getArgument(0);
                    ReflectionTestUtils.setField(toSave, "id", 1L);
                    return toSave;
                });

        VenueResponse created = venueService.createVenue(new CreateVenueRequest("Arena Sofia", "Sofia", 20, 30));

        assertThat(created.id()).isEqualTo(1L);
        assertThat(created.name()).isEqualTo("Arena Sofia");
        assertThat(created.city()).isEqualTo("Sofia");
        assertThat(created.rows()).isEqualTo(20);
        assertThat(created.seatsPerRow()).isEqualTo(30);
        assertThat(created.totalSeats()).isEqualTo(600);
    }

    @Test
    void createVenue_passesRequestFieldsToRepository() {
        when(venueRepository.save(any(Venue.class))).thenAnswer(invocation -> invocation.getArgument(0));

        venueService.createVenue(new CreateVenueRequest("Arena Sofia", "Sofia", 20, 30));

        ArgumentCaptor<Venue> captor = ArgumentCaptor.forClass(Venue.class);
        verify(venueRepository).save(captor.capture());
        Venue saved = captor.getValue();
        assertThat(saved.getId()).isNull();
        assertThat(saved.getName()).isEqualTo("Arena Sofia");
        assertThat(saved.getCity()).isEqualTo("Sofia");
        assertThat(saved.getRowCount()).isEqualTo(20);
        assertThat(saved.getSeatsPerRow()).isEqualTo(30);
    }

    @Test
    void getVenueById_existingId_returnsVenue() {
        when(venueRepository.findById(1L)).thenReturn(Optional.of(venueWithId(1L, "Arena Sofia", "Sofia", 20, 30)));

        Optional<VenueResponse> result = venueService.getVenueById(1L);

        assertThat(result).isPresent();
        assertThat(result.get().name()).isEqualTo("Arena Sofia");
        assertThat(result.get().totalSeats()).isEqualTo(600);
    }

    @Test
    void getVenueById_unknownId_returnsEmpty() {
        when(venueRepository.findById(99L)).thenReturn(Optional.empty());

        assertThat(venueService.getVenueById(99L)).isEmpty();
    }

    @Test
    void getAllVenues_mapsAllVenues() {
        when(venueRepository.findAll()).thenReturn(List.of(
                venueWithId(1L, "Arena Sofia", "Sofia", 20, 30),
                venueWithId(2L, "NDK", "Sofia", 40, 50)
        ));

        List<VenueResponse> result = venueService.getAllVenues();

        assertThat(result).extracting(VenueResponse::name).containsExactly("Arena Sofia", "NDK");
        assertThat(result).extracting(VenueResponse::totalSeats).containsExactly(600, 2000);
    }

    @Test
    void getAllVenues_noVenues_returnsEmptyList() {
        when(venueRepository.findAll()).thenReturn(List.of());

        assertThat(venueService.getAllVenues()).isEmpty();
    }
}
