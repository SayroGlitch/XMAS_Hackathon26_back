package com.volnet.backend.common;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public record Api<T>(boolean success, String message, T data) {
    public static <T> Api<T> ok(T data) {
        return new Api<>(true, "OK", data);
    }

    public static void require(boolean valid, String message) {
        if (!valid) throw new ResponseStatusException(HttpStatus.CONFLICT, message);
    }

    public static void allow(boolean valid) {
        if (!valid) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Access denied");
    }

    public static ResponseStatusException bad(String reason) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
    }
}
