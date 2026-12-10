package com.kaloyan.catalog.concert;
import java.util.*;

import com.kaloyan.catalog.concert.dto.ConcertResponse;
import com.kaloyan.catalog.concert.dto.CreateConcertRequest;

import org.springframework.stereotype.Service;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

@Service
public class ConcertService {
    // we use concurrent because there may be 2 request on the same time and this can brake a plain Map obj.
    private final Map<Long, ConcertResponse> concerts = new ConcurrentHashMap<>();
    private final AtomicLong nextId = new AtomicLong(0);

    public List<ConcertResponse> findAll() {
        return new ArrayList<>(concerts.values());
    }
    public Optional<ConcertResponse> findById(Long id) {
        return Optional.ofNullable(concerts.get(id));
    }
    public ConcertResponse create(CreateConcertRequest request) {
        long id = nextId.getAndIncrement();

        ConcertResponse concert = new ConcertResponse(
                id,
                request.name(),
                request.artist(),
                request.date()
        );
        concerts.put(id, concert);
        return concert;
    }

}

