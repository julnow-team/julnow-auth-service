package com.julnow.auth.controller;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.julnow.auth.model.dto.response.payment.AdminPlanListResponse;
import com.julnow.auth.model.user.Permission;
import com.julnow.auth.service.service.AdminAuthService;
import com.julnow.auth.service.service.AdminSubscriptionService;

// SecurityConfig already asks for the ADMIN role here
@RestController
@RequestMapping("/api/admin/auth/plans")
public class AdminPlanController {

    private final AdminAuthService adminAuthService;
    private final AdminSubscriptionService adminSubscriptionService;

    public AdminPlanController(AdminAuthService adminAuthService, AdminSubscriptionService adminSubscriptionService) {
        this.adminAuthService = adminAuthService;
        this.adminSubscriptionService = adminSubscriptionService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('PAYMENTS_VIEW')")
    public AdminPlanListResponse findAll(@AuthenticationPrincipal Long adminId) {
        adminAuthService.checkPermission(adminId, Permission.PAYMENTS_VIEW);
        return adminSubscriptionService.findPlans();
    }
}
