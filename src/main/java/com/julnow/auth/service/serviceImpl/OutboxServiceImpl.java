package com.julnow.auth.service.serviceImpl;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.julnow.auth.mapper.outbox.OutboxMapper;
import com.julnow.auth.model.dto.response.PageResponse;
import com.julnow.auth.model.dto.response.outbox.OutboxResponse;
import com.julnow.auth.model.outbox.OutboxEmail;
import com.julnow.auth.model.outbox.OutboxType;
import com.julnow.auth.model.user.User;
import com.julnow.auth.service.service.OutboxService;

// There is no mail server, an email is only a row
@Service
public class OutboxServiceImpl implements OutboxService {

    private static final Logger log = LoggerFactory.getLogger(OutboxServiceImpl.class);

    private final OutboxMapper outboxMapper;

    public OutboxServiceImpl(OutboxMapper outboxMapper) {
        this.outboxMapper = outboxMapper;
    }

    @Override
    @Transactional
    public void send(User user, OutboxType type, String subject, String body) {
        OutboxEmail email = new OutboxEmail(user.getId(), user.getEmail(), type, subject, body);
        outboxMapper.insert(email);
        log.info("Outbox email {}: {}", email.getId(), type);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<OutboxResponse> findAll(int page, int size) {
        List<OutboxResponse> items = outboxMapper.findAll(size, (long) page * size).stream()
                .map(OutboxResponse::from)
                .toList();
        return PageResponse.of(items, page, size, outboxMapper.countAll());
    }
}
