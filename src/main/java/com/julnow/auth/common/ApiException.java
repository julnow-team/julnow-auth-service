package com.julnow.auth.common;

import org.springframework.http.HttpStatus;

// Throw this from a service to send an error with a code the web can read
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;
    private final Integer attemptsLeft;
    // Seconds, only for 429
    private final Integer retryAfter;

    public ApiException(HttpStatus status, String code, String detail) {
        this(status, code, detail, null, null);
    }

    public ApiException(HttpStatus status, String code, String detail, Integer attemptsLeft, Integer retryAfter) {
        super(detail);
        this.status = status;
        this.code = code;
        this.attemptsLeft = attemptsLeft;
        this.retryAfter = retryAfter;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }

    public Integer getAttemptsLeft() {
        return attemptsLeft;
    }

    public Integer getRetryAfter() {
        return retryAfter;
    }
}
