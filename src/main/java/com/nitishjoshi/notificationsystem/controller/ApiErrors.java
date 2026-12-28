package com.nitishjoshi.notificationsystem.controller;

import com.nitishjoshi.notificationsystem.service.UsageLimits.LimitReachedException;
import com.nitishjoshi.notificationsystem.service.Verifications.NotVerifiedException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/** Errors come back as JSON with a sentence a person can read. */
@RestControllerAdvice
public class ApiErrors extends ResponseEntityExceptionHandler {

    @ExceptionHandler(IllegalArgumentException.class)
    public ProblemDetail badRequest(IllegalArgumentException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    @ExceptionHandler(NotVerifiedException.class)
    public ProblemDetail notVerified(NotVerifiedException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, e.getMessage());
    }

    /** Postgres or Redis is away. Nothing was accepted, so the caller may simply try again. */
    @ExceptionHandler(DataAccessResourceFailureException.class)
    public ProblemDetail unavailable() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, "Something here is down. Try again in a minute.");
    }

    @ExceptionHandler(LimitReachedException.class)
    public ProblemDetail tooMany(LimitReachedException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS, e.getMessage());
    }
}
