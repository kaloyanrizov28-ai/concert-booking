package com.kaloyan.catalog.concert;

import com.kaloyan.catalog.concert.dto.ConcertResponse;
import com.kaloyan.catalog.concert.dto.CreateConcertRequest;
import com.kaloyan.catalog.concert.dto.SeatResponse;
import com.kaloyan.catalog.venue.Venue;
import com.kaloyan.catalog.venue.VenueNotFoundException;
import com.kaloyan.catalog.venue.VenueRepository;
import com.kaloyan.events.catalog.ConcertCreated;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ConcertServiceTest {

    private static final LocalDate DATE = LocalDate.of(2027, 7, 15);
    private static final BigDecimal PRICE = new BigDecimal("50.00");

    @Mock
    private ConcertRepository concertRepository;

    @Mock
    private VenueRepository venueRepository;

    @Mock
    private SeatRepository seatRepository;

    @Mock
    private ConcertEventPublisher concertEventPublisher;

    @Captor
    private ArgumentCaptor<List<Seat>> seatsCaptor;

    @InjectMocks
    private ConcertService concertService;

    // The database assigns ids; in a unit test we simulate that with reflection.
    private static Venue venueWithId(Long id, String name) {
        Venue venue = new Venue(name, "Sofia", 20, 30);
        ReflectionTestUtils.setField(venue, "id", id);
        return venue;
    }

    private static Concert concertWithId(Long id, String name, String artist, Venue venue) {
        Concert concert = new Concert(name, artist, DATE, venue);
        ReflectionTestUtils.setField(concert, "id", id);
        return concert;
    }

    @Test
    void create_existingVenue_savesConcertAndReturnsResponse() {
        Venue venue = venueWithId(5L, "Arena Sofia");
        when(venueRepository.findById(5L)).thenReturn(Optional.of(venue));
        when(concertRepository.save(any(Concert.class))).thenAnswer(invocation -> {
            Concert toSave = invocation.getArgument(0);
            ReflectionTestUtils.setField(toSave, "id", 1L);
            return toSave;
        });

        ConcertResponse created = concertService.create(
                new CreateConcertRequest("Hills of Rock", "Metallica", DATE, 5L, PRICE));

        assertThat(created.id()).isEqualTo(1L);
        assertThat(created.name()).isEqualTo("Hills of Rock");
        assertThat(created.artist()).isEqualTo("Metallica");
        assertThat(created.date()).isEqualTo(DATE);
        assertThat(created.venueId()).isEqualTo(5L);
        assertThat(created.venueName()).isEqualTo("Arena Sofia");
    }

    @Test
    void create_existingVenue_passesRequestFieldsToRepository() {
        Venue venue = venueWithId(5L, "Arena Sofia");
        when(venueRepository.findById(5L)).thenReturn(Optional.of(venue));
        when(concertRepository.save(any(Concert.class))).thenAnswer(invocation -> {
            Concert toSave = invocation.getArgument(0);
            ReflectionTestUtils.setField(toSave, "id", 1L);
            return toSave;
        });

        concertService.create(new CreateConcertRequest("Hills of Rock", "Metallica", DATE, 5L, PRICE));

        ArgumentCaptor<Concert> captor = ArgumentCaptor.forClass(Concert.class);
        verify(concertRepository).save(captor.capture());
        Concert saved = captor.getValue();
        assertThat(saved.getName()).isEqualTo("Hills of Rock");
        assertThat(saved.getArtist()).isEqualTo("Metallica");
        assertThat(saved.getDate()).isEqualTo(DATE);
        assertThat(saved.getVenue()).isSameAs(venue);
    }

    @Test
    void create_unknownVenue_throwsAndDoesNotSave() {
        when(venueRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> concertService.create(
                new CreateConcertRequest("Hills of Rock", "Metallica", DATE, 99L, PRICE)))
                .isInstanceOf(VenueNotFoundException.class)
                .hasMessage("Venue with id 99 not found");

        verify(concertRepository, never()).save(any());
    }

    @Test
    void findById_existingId_returnsConcert() {
        Venue venue = venueWithId(5L, "Arena Sofia");
        when(concertRepository.findByIdWithVenue(1L))
                .thenReturn(Optional.of(concertWithId(1L, "Hills of Rock", "Metallica", venue)));

        Optional<ConcertResponse> result = concertService.findById(1L);

        assertThat(result).isPresent();
        assertThat(result.get().name()).isEqualTo("Hills of Rock");
        assertThat(result.get().venueId()).isEqualTo(5L);
        assertThat(result.get().venueName()).isEqualTo("Arena Sofia");
    }

    @Test
    void findById_unknownId_returnsEmpty() {
        when(concertRepository.findByIdWithVenue(99L)).thenReturn(Optional.empty());

        assertThat(concertService.findById(99L)).isEmpty();
    }

    @Test
    void findAll_mapsAllConcerts() {
        Venue arena = venueWithId(5L, "Arena Sofia");
        Venue ndk = venueWithId(6L, "NDK");
        when(concertRepository.findAllWithVenue()).thenReturn(List.of(
                concertWithId(1L, "Hills of Rock", "Metallica", arena),
                concertWithId(2L, "Jazz Night", "Miles Tribute", ndk)
        ));

        List<ConcertResponse> result = concertService.findAll();

        assertThat(result).extracting(ConcertResponse::name)
                .containsExactly("Hills of Rock", "Jazz Night");
        assertThat(result).extracting(ConcertResponse::venueName)
                .containsExactly("Arena Sofia", "NDK");
    }

    @Test
    void findAll_noConcerts_returnsEmptyList() {
        when(concertRepository.findAllWithVenue()).thenReturn(List.of());

        assertThat(concertService.findAll()).isEmpty();
    }

    // ---------- seats ----------

    @Test
    void create_generatesOneSeatPerPositionInVenue() {
        // venueWithId creates a venue with 20 rows x 30 seats = 600 seats
        when(venueRepository.findById(5L)).thenReturn(Optional.of(venueWithId(5L, "Arena Sofia")));
        when(concertRepository.save(any(Concert.class))).thenAnswer(invocation -> {
            Concert toSave = invocation.getArgument(0);
            ReflectionTestUtils.setField(toSave, "id", 1L);
            return toSave;
        });

        concertService.create(new CreateConcertRequest("Hills of Rock", "Metallica", DATE, 5L, PRICE));

        verify(seatRepository).saveAll(seatsCaptor.capture());
        List<Seat> seats = seatsCaptor.getValue();
        assertThat(seats).hasSize(600);
        assertThat(seats.get(0).getRow()).isEqualTo(1);
        assertThat(seats.get(0).getNumber()).isEqualTo(1);
        assertThat(seats.get(599).getRow()).isEqualTo(20);
        assertThat(seats.get(599).getNumber()).isEqualTo(30);
        assertThat(seats).allMatch(seat -> seat.getPrice().equals(PRICE));
    }

    @Test
    void create_unknownVenue_savesNoSeats() {
        when(venueRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> concertService.create(
                new CreateConcertRequest("Hills of Rock", "Metallica", DATE, 99L, PRICE)))
                .isInstanceOf(VenueNotFoundException.class);

        verify(seatRepository, never()).saveAll(any());
    }

    @Test
    void findAllSeatsByConcertId_existingConcert_returnsSeats() {
        Concert concert = concertWithId(1L, "Hills of Rock", "Metallica", venueWithId(5L, "Arena Sofia"));
        when(concertRepository.existsById(1L)).thenReturn(true);
        when(seatRepository.findByConcertIdOrderBySeatRowAscNumberAsc(1L)).thenReturn(List.of(
                new Seat(concert, 1, 1, PRICE),
                new Seat(concert, 1, 2, PRICE)
        ));

        List<SeatResponse> seats = concertService.findAllSeatsByConcertId(1L);

        assertThat(seats).hasSize(2);
        assertThat(seats.get(0).row()).isEqualTo(1);
        assertThat(seats.get(1).seatNumber()).isEqualTo(2);
        assertThat(seats.get(0).price()).isEqualTo(PRICE);
    }

    @Test
    void findAllSeatsByConcertId_unknownConcert_throws() {
        when(concertRepository.existsById(99L)).thenReturn(false);

        assertThatThrownBy(() -> concertService.findAllSeatsByConcertId(99L))
                .isInstanceOf(ConcertNotFoundException.class)
                .hasMessage("Concert 99 not found");
    }

    // ---------- event publishing ----------

    @Test
    void create_publishesConcertCreatedEvent() {
        when(venueRepository.findById(5L)).thenReturn(Optional.of(venueWithId(5L, "Arena Sofia")));
        when(concertRepository.save(any(Concert.class))).thenAnswer(invocation -> {
            Concert toSave = invocation.getArgument(0);
            ReflectionTestUtils.setField(toSave, "id", 1L);
            return toSave;
        });

        concertService.create(new CreateConcertRequest("Hills of Rock", "Metallica", DATE, 5L, PRICE));

        ArgumentCaptor<ConcertCreated> eventCaptor = ArgumentCaptor.forClass(ConcertCreated.class);
        verify(concertEventPublisher).publish(eventCaptor.capture());
        ConcertCreated event = eventCaptor.getValue();
        assertThat(event.concertId()).isEqualTo(1L);
        assertThat(event.name()).isEqualTo("Hills of Rock");
        assertThat(event.artist()).isEqualTo("Metallica");
        assertThat(event.date()).isEqualTo(DATE);
        assertThat(event.venueId()).isEqualTo(5L);
        assertThat(event.seats()).hasSize(600);
        assertThat(event.eventId()).isNotNull();
    }

    @Test
    void create_unknownVenue_doesNotPublishEvent() {
        when(venueRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> concertService.create(
                new CreateConcertRequest("Hills of Rock", "Metallica", DATE, 99L, PRICE)))
                .isInstanceOf(VenueNotFoundException.class);

        verify(concertEventPublisher, never()).publish(any());
    }
}
