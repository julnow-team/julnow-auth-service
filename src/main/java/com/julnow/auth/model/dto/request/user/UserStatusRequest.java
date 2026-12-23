package com.julnow.auth.model.dto.request.user;

// status is text, so a wrong value can answer STATUS_INVALID
public record UserStatusRequest(
        String status,
        String reason) {
}
