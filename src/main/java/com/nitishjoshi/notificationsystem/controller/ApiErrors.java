package com.nitishjoshi.notificationsystem.controller;

import com.nitishjoshi.notificationsystem.provider.DraftWriter.NoDraftException;
import com.nitishjoshi.notificationsystem.service.DatabaseAwayException;
import com.nitishjoshi.notificationsystem.service.NotThereException;
import com.nitishjoshi.notificationsystem.service.NotificationService.KeyReusedException;
import com.nitishjoshi.notificationsystem.service.UsageLimits.LimitReachedException;
import com.nitishjoshi.notificationsystem.service.Verifications.NotVerifiedException;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.TransactionException;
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

    @ExceptionHandler(NotThereException.class)
    public ProblemDetail notThere(NotThereException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }

    @ExceptionHandler(NoDraftException.class)
    public ProblemDetail noDraft(NoDraftException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, e.getMessage());
    }

    /** Two requests at the same moment wanted to save the same thing, and Postgres let one of them in. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ProblemDetail savedAlready() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "That was saved a moment ago");
    }

    /** Postgres or Redis is away. The caller did nothing wrong and may simply try again, best with an Idempotency-Key. */
    @ExceptionHandler({DataAccessException.class, TransactionException.class})
    public ProblemDetail unavailable(RuntimeException e) {
        if (!DatabaseAwayException.isReasonOf(e)) {
            throw e; // a mistake of ours, and that is a 500
        }
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, "Something here is down. Try again in a minute.");
    }

    @ExceptionHandler(LimitReachedException.class)
    public ProblemDetail tooMany(LimitReachedException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS, e.getMessage());
    }
}
