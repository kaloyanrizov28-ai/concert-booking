package com.kaloyan.catalog.concert;

public class ConcertNotFoundException extends RuntimeException {
    public ConcertNotFoundException(Long id){
        super("Concert " + id + " not found");
    }
}
