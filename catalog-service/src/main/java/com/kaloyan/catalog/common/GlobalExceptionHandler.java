package com.kaloyan.catalog.common;

import com.kaloyan.catalog.concert.ConcertNotFoundException;
import com.kaloyan.catalog.venue.VenueNotFoundException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.LinkedHashMap;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {
    @ExceptionHandler(MethodArgumentNotValidException.class)

    public ProblemDetail handleValidation(MethodArgumentNotValidException ex){
        Map<String,String> errors = new LinkedHashMap<>();
        for(FieldError fieldError : ex.getBindingResult().getFieldErrors()){
            errors.putIfAbsent(fieldError.getField(),fieldError.getDefaultMessage());
        }

        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST, "Some fields are wrong");
        problem.setTitle("Validation Failed");
        problem.setProperty("errors",errors);
        return problem;
    }

    @ExceptionHandler(VenueNotFoundException.class)
    public ProblemDetail handleVenueNotFound(VenueNotFoundException ex){
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.NOT_FOUND, "Venue not found"
        );
        problem.setTitle("Venue not found");
        return problem;
    }
    @ExceptionHandler(ConcertNotFoundException.class)
    public ProblemDetail handleConcertNotFound(ConcertNotFoundException ex){
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                HttpStatus.NOT_FOUND, "Concert not found"
        );
        problem.setTitle("Concert not found");
        return problem;
    }
}
