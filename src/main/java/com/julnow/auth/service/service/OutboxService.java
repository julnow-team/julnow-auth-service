package com.julnow.auth.service.service;

import com.julnow.auth.model.dto.response.PageResponse;
import com.julnow.auth.model.dto.response.outbox.OutboxResponse;
import com.julnow.auth.model.outbox.OutboxType;
import com.julnow.auth.model.user.User;

public interface OutboxService {

    void send(User user, OutboxType type, String subject, String body);

    PageResponse<OutboxResponse> findAll(int page, int size);
}
