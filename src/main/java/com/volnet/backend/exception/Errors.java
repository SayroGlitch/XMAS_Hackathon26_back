package com.volnet.backend.exception;

import static com.volnet.backend.common.Api.*;

import com.volnet.backend.common.*;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.*;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.server.ResponseStatusException;

import java.time.*;
import java.util.*;

@RestControllerAdvice
@lombok.extern.slf4j.Slf4j
public class Errors {
    public record Failure(
            boolean success,
            String errorCode,
            String message,
            Map<String, String> errors,
            Instant timestamp) {}

    public static Failure failure(int code, String message, Map<String, String> fields) {
        return new Failure(
                false,
                code == 400 ? "VALIDATION_ERROR" : HttpStatus.valueOf(code).name(),
                message,
                fields,
                Instant.now());
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<Failure> handle(Exception e) {
        Map<String, String> fields = new TreeMap<>();
        int code = 400;
        String msg = "Invalid input";
        if (e instanceof MethodArgumentNotValidException v) {
            v.getFieldErrors()
                    .forEach(
                            f ->
                                    fields.put(
                                            f.getField(),
                                            Objects.toString(f.getDefaultMessage(), "Invalid")));
        } else if (e instanceof ResponseStatusException s) {
            code = s.getStatusCode().value();
            msg = s.getReason();
        } else if (e instanceof DataIntegrityViolationException) {
            code = 409;
            msg = "Conflicting or invalid data";
        } else if (e instanceof org.springframework.security.access.AccessDeniedException) {
            code = 403;
            msg = "Access denied";
        } else if (e instanceof MaxUploadSizeExceededException) {
            code = 413;
        } else if (e instanceof ErrorResponse r) {
            code = r.getStatusCode().value();
        } else if (!(e instanceof IllegalArgumentException
                || e instanceof DateTimeException
                || e instanceof org.springframework.http.converter.HttpMessageNotReadableException
                || e instanceof org.springframework.beans.TypeMismatchException)) {
            log.error(
                    "Request failed in {} at {}",
                    e.getClass().getName(),
                    Arrays.stream(e.getStackTrace()).findFirst());
            code = 500;
            msg = "Internal error";
        }
        return ResponseEntity.status(code).body(failure(code, msg, fields));
    }
}
