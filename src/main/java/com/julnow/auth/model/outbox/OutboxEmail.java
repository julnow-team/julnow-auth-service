package com.julnow.auth.model.outbox;

import java.time.Instant;

// A simulated email. Admins can read it, so never put a code, password or link in it
public class OutboxEmail {

    private Long id;

    private Long userId;

    private String toEmail;

    private OutboxType type;

    private String subject;

    private String body;

    private Instant createdAt;

    protected OutboxEmail() {
    }

    public OutboxEmail(Long userId, String toEmail, OutboxType type, String subject, String body) {
        this.userId = userId;
        this.toEmail = toEmail;
        this.type = type;
        this.subject = subject;
        this.body = body;
    }

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public String getToEmail() {
        return toEmail;
    }

    public OutboxType getType() {
        return type;
    }

    public String getSubject() {
        return subject;
    }

    public String getBody() {
        return body;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
