package com.julnow.auth.model.dto.response.outbox;

import java.time.Instant;

import com.julnow.auth.model.outbox.OutboxEmail;
import com.julnow.auth.model.outbox.OutboxType;

public record OutboxResponse(
        Long id,
        Long userId,
        String toEmail,
        OutboxType type,
        String subject,
        String body,
        Instant createdAt) {

    public static OutboxResponse from(OutboxEmail email) {
        return new OutboxResponse(email.getId(), email.getUserId(), email.getToEmail(), email.getType(),
                email.getSubject(), email.getBody(), email.getCreatedAt());
    }
}
