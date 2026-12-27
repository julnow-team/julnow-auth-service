package com.julnow.auth.controller;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.julnow.auth.model.dto.response.PageResponse;
import com.julnow.auth.model.dto.response.payment.AdminSubscriptionDetailResponse;
import com.julnow.auth.model.dto.response.payment.AdminSubscriptionResponse;
import com.julnow.auth.model.dto.response.payment.SubscriptionStatsResponse;
import com.julnow.auth.model.subscription.BillingStatus;
import com.julnow.auth.model.subscription.PlanFilter;
import com.julnow.auth.model.subscription.SubscriptionFilter;
import com.julnow.auth.model.subscription.SubscriptionHealth;
import com.julnow.auth.model.subscription.SubscriptionStatus;
import com.julnow.auth.model.user.Permission;
import com.julnow.auth.service.service.AdminAuthService;
import com.julnow.auth.service.service.AdminSubscriptionService;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

// SecurityConfig already asks for the ADMIN role here. The admin is checked in the database too
@RestController
@RequestMapping("/api/admin/auth/subscriptions")
public class AdminSubscriptionController {

    private final AdminAuthService adminAuthService;
    private final AdminSubscriptionService adminSubscriptionService;

    public AdminSubscriptionController(AdminAuthService adminAuthService,
                                       AdminSubscriptionService adminSubscriptionService) {
        this.adminAuthService = adminAuthService;
        this.adminSubscriptionService = adminSubscriptionService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('PAYMENTS_VIEW')")
    public PageResponse<AdminSubscriptionResponse> findAll(
            @AuthenticationPrincipal Long adminId,
            @RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) SubscriptionHealth health,
            @RequestParam(required = false) SubscriptionStatus status,
            @RequestParam(required = false) PlanFilter plan,
            @RequestParam(required = false) BillingStatus billing,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "10") @Min(1) @Max(50) int size) {
        adminAuthService.checkPermission(adminId, Permission.PAYMENTS_VIEW);
        return adminSubscriptionService.findAll(new SubscriptionFilter(q, health, status, plan, billing), page, size);
    }

    @GetMapping("/stats")
    @PreAuthorize("hasAuthority('PAYMENTS_VIEW')")
    public SubscriptionStatsResponse stats(@AuthenticationPrincipal Long adminId) {
        adminAuthService.checkPermission(adminId, Permission.PAYMENTS_VIEW);
        return adminSubscriptionService.stats();
    }

    @GetMapping("/{id:\\d+}")
    @PreAuthorize("hasAuthority('PAYMENTS_VIEW')")
    public AdminSubscriptionDetailResponse find(@AuthenticationPrincipal Long adminId, @PathVariable Long id) {
        adminAuthService.checkPermission(adminId, Permission.PAYMENTS_VIEW);
        return adminSubscriptionService.find(id);
    }
}
