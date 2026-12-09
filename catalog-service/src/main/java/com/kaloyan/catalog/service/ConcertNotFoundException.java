package com.kaloyan.catalog.service;

public class ConcertNotFoundException extends RuntimeException {
    public ConcertNotFoundException(Long id){
        super("Concert " + id + " not found");
    }
}
