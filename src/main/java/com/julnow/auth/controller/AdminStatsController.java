package com.julnow.auth.controller;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.julnow.auth.model.dto.response.stats.AuthStatsResponse;
import com.julnow.auth.service.service.AdminStatsService;

// SecurityConfig already asks for the ADMIN role here
@RestController
@RequestMapping("/api/admin/auth")
public class AdminStatsController {

    private final AdminStatsService adminStatsService;

    public AdminStatsController(AdminStatsService adminStatsService) {
        this.adminStatsService = adminStatsService;
    }

    // Only 30 days for now, a range parameter is ignored
    @GetMapping("/stats")
    @PreAuthorize("hasAuthority('OVERVIEW_VIEW')")
    public AuthStatsResponse stats() {
        return adminStatsService.stats();
    }
}
