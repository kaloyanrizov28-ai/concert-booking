package com.kaloyan.catalog.venue.dto;

import jakarta.validation.constraints.*;

public record CreateVenueRequest(
        @NotBlank(message = "Name is required")
        @Size(max = 50, message = "Name must be at most 50 chars")
        String name,
        @NotBlank(message = "City is required")
        @Size(max = 50,message = "City must be at most 50 chars" )
        String city,
        @NotNull(message = "Rows are required")
        @Min(1)
        @Max(value = 50,message = "At most 50 rows")
        Integer rows,
        @NotNull(message = "Seats per row are required")
        @Min(1)
        @Max(value = 50,message = "At most 50 Rows")
        Integer seatsPerRow
) {

}
