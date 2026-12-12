package com.kaloyan.catalog.concert;

import com.kaloyan.catalog.concert.dto.ConcertResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ConcertController.class)
class ConcertControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ConcertService concertService;

    @Test
    void getConcertById_Returns200() throws Exception {
        ConcertResponse concertResponse = new ConcertResponse(1L,"Hills of Rock","Metallica", LocalDate.of(2027, 7, 15), 5L, "Arena Sofia");
        when(concertService.findById(1L)).thenReturn(Optional.of(concertResponse));

        mockMvc.perform(get("/concerts/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.name").value("Hills of Rock"));
    }

    @Test
    void getConcertById_Returns404() throws Exception {
        when(concertService.findById(99L)).thenReturn(Optional.empty());

        mockMvc.perform(get("/concerts/99"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Concert 99 not found"));
    }

    @Test
    void getAllConcertsWithAConcert_Returns200() throws Exception {
        ConcertResponse concertResponse = new ConcertResponse(1L,"Hills of Rock","Metallica", LocalDate.of(2027, 7, 15), 5L, "Arena Sofia");
        when(concertService.findAll()).thenReturn(List.of(concertResponse));

        mockMvc.perform(get("/concerts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(1));
    }

    @Test
    void getAllConcertsWithoutAConcert_Returns200() throws Exception {
        when(concertService.findAll()).thenReturn(List.of());
        mockMvc.perform(get("/concerts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void createConcert_validRequest_Returns201() throws Exception {
        ConcertResponse concertResponse = new ConcertResponse(1L,"Hills of Rock","Metallica", LocalDate.of(2027, 7, 15), 5L, "Arena Sofia");
        when(concertService.create(any())).thenReturn(concertResponse);
        String body = """
        {"name": "Hills of Rock", "artist": "Metallica", "date": "2027-07-15", "venueId": 5, "ticketPrice": 50.00}
        """;

        mockMvc.perform(post("/concerts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.name").value("Hills of Rock"))
                .andExpect(jsonPath("$.artist").value("Metallica"))
                .andExpect(jsonPath("$.date").value("2027-07-15"));

        verify(concertService).create(any());
    }

    @Test
    void createConcert_missingName_Returns400() throws Exception {
        String body = """
        {"artist": "Metallica", "date": "2027-07-15", "venueId": 5, "ticketPrice": 50.00}
        """;

        mockMvc.perform(post("/concerts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.name").value("Name is required"));

        verify(concertService, never()).create(any());
    }

    @Test
    void createConcert_pastDate_Returns400() throws Exception {
        String body = """
        {"name": "Hills of Rock", "artist": "Metallica", "date": "2020-01-01", "venueId": 5, "ticketPrice": 50.00}
        """;

        mockMvc.perform(post("/concerts")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.date").value("Date must be in the future"));

        verify(concertService, never()).create(any());
    }

}