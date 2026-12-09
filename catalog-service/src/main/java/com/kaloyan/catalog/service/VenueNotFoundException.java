package com.kaloyan.catalog.service;

public class VenueNotFoundException extends RuntimeException {
    public VenueNotFoundException(Long id) {
        super("Venue with id " + id + " not found");
    }
}
