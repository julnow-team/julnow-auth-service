package com.julnow.auth.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.julnow.auth.model.dto.response.payment.BillingRunResponse;
import com.julnow.auth.model.user.Permission;
import com.julnow.auth.service.service.AdminAuthService;
import com.julnow.auth.service.service.BillingService;

// SecurityConfig already asks for the ADMIN role here
@RestController
@RequestMapping("/api/admin/auth/billing")
public class AdminBillingController {

    private static final Logger log = LoggerFactory.getLogger(AdminBillingController.class);

    private final AdminAuthService adminAuthService;
    private final BillingService billingService;

    public AdminBillingController(AdminAuthService adminAuthService, BillingService billingService) {
        this.adminAuthService = adminAuthService;
        this.billingService = billingService;
    }

    // The job charges cards, so the admin is checked in the database too, the token can be old
    @PostMapping("/run")
    @PreAuthorize("hasAuthority('PAYMENTS_MANAGE')")
    public BillingRunResponse run(@AuthenticationPrincipal Long adminId) {
        if (!adminAuthService.currentAdmin(adminId).permissions().contains(Permission.PAYMENTS_MANAGE.name())) {
            throw new AccessDeniedException("PAYMENTS_MANAGE is needed");
        }
        log.info("Admin {} runs the billing job", adminId);
        return billingService.run();
    }
}
