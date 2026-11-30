package com.julnow.auth.common;

import com.fasterxml.jackson.annotation.JsonInclude;

// The one error body for every endpoint: { code, detail, attemptsLeft }
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ErrorResponse(String code, String detail, Integer attemptsLeft) {

    public ErrorResponse(String code, String detail) {
        this(code, detail, null);
    }
}
