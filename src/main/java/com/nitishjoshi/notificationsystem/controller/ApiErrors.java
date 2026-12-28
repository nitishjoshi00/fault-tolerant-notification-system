package com.nitishjoshi.notificationsystem.controller;

import com.nitishjoshi.notificationsystem.service.NotificationService.KeyReusedException;
import com.nitishjoshi.notificationsystem.service.UsageLimits.LimitReachedException;
import com.nitishjoshi.notificationsystem.service.Verifications.NotVerifiedException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/** Errors come back as JSON with a sentence a person can read. */
@RestControllerAdvice
public class ApiErrors extends ResponseEntityExceptionHandler {

    /** Says which field is wrong, where Spring would only say "Invalid request content". */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException e,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        FieldError wrong = e.getFieldError();
        String text = wrong == null ? "Something is missing in the request" : switch (wrong.getField()) {
            case "contentOrTemplate", "code" -> wrong.getDefaultMessage();
            default -> wrong.getField() + " " + wrong.getDefaultMessage();
        };
        return ResponseEntity.badRequest().body(ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, text));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ProblemDetail badRequest(IllegalArgumentException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    @ExceptionHandler(KeyReusedException.class)
    public ProblemDetail keyReused(KeyReusedException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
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
