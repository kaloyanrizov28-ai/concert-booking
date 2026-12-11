package com.kaloyan.catalog.venue;


import com.kaloyan.catalog.venue.dto.VenueResponse;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Optional;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import org.springframework.http.MediaType;

@WebMvcTest(VenueController.class)
class VenueControllerTest {
    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private VenueService venueService;

    @Test
    void getVenueById_existingVenue_returns200() throws Exception {
        //Given
        VenueResponse venue = new VenueResponse(1L, "Arena Sofia", "Sofia", 20, 30, 600);
        when(venueService.getVenueById(1L)).thenReturn(Optional.of(venue));

        mockMvc.perform(get("/venues/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Arena Sofia"))
                .andExpect(jsonPath("$.totalSeats").value(600));
    }

    @Test
    void getVenueById_notExistingVenue_returns404() throws Exception {
        when(venueService.getVenueById(99L)).thenReturn(Optional.empty());

        mockMvc.perform(get("/venues/99"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Venue with id 99 not found"));
    }

    @Test
    void getAllVenues_existingVenue_returns200() throws Exception {
        when(venueService.getAllVenues()).thenReturn(List.of(
                new VenueResponse(1L, "Arena Sofia", "Sofia", 20, 30, 600),
                new VenueResponse(2L, "NDK", "Sofia", 40, 50, 2000)
        ));

        mockMvc.perform(get("/venues"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Arena Sofia"))
                .andExpect(jsonPath("$[1].name").value("NDK"));
    }

    @Test
    void getAllVenues_notExistingVenue_returns200() throws Exception {
        when(venueService.getAllVenues()).thenReturn(List.of());
        mockMvc.perform(get("/venues"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void createVenue_validRequest_returns201() throws Exception {
        VenueResponse created = new VenueResponse(1L, "Arena Sofia", "Sofia", 20, 30, 600);
        when(venueService.createVenue(any())).thenReturn(created);


        String body = """
                {"name": "Arena Sofia", "city": "Sofia", "rows": 20, "seatsPerRow": 30}
                """;
        mockMvc.perform(post("/venues")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Arena Sofia"));

    }

    @Test
    void create_missingRows_returns400() throws Exception {
        String body = """
                {"name": "Arena Sofia", "city": "Sofia", "seatsPerRow": 30}
                """;

        mockMvc.perform(post("/venues")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.rows").exists());

        verify(venueService, never()).createVenue(any());
    }
}