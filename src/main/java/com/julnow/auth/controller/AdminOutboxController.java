package com.julnow.auth.controller;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.julnow.auth.model.dto.response.PageResponse;
import com.julnow.auth.model.dto.response.outbox.OutboxResponse;
import com.julnow.auth.service.service.OutboxService;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

// The simulated emails. SecurityConfig already asks for the ADMIN role here
@RestController
@RequestMapping("/api/admin/auth/outbox")
public class AdminOutboxController {

    private final OutboxService outboxService;

    public AdminOutboxController(OutboxService outboxService) {
        this.outboxService = outboxService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('PAYMENTS_VIEW')")
    public PageResponse<OutboxResponse> findAll(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "10") @Min(1) @Max(50) int size) {
        return outboxService.findAll(page, size);
    }
}
