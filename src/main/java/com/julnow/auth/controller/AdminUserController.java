package com.julnow.auth.controller;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.julnow.auth.model.dto.request.user.UserStatusRequest;
import com.julnow.auth.model.dto.response.PageResponse;
import com.julnow.auth.model.dto.response.user.AdminUserResponse;
import com.julnow.auth.model.dto.response.user.UserStatsResponse;
import com.julnow.auth.model.subscription.BillingStatus;
import com.julnow.auth.model.subscription.PlanFilter;
import com.julnow.auth.model.user.Role;
import com.julnow.auth.model.user.UserFilter;
import com.julnow.auth.model.user.UserStatus;
import com.julnow.auth.model.user.UserTrust;
import com.julnow.auth.service.service.AdminUserService;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

// SecurityConfig already asks for the ADMIN role here, each endpoint checks the permission
@RestController
@RequestMapping("/api/admin/users")
public class AdminUserController {

    private final AdminUserService adminUserService;

    public AdminUserController(AdminUserService adminUserService) {
        this.adminUserService = adminUserService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('USERS_VIEW')")
    public PageResponse<AdminUserResponse> users(
            @RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) Role role,
            @RequestParam(required = false) UserStatus status,
            @RequestParam(required = false) UserTrust trust,
            @RequestParam(required = false) PlanFilter plan,
            @RequestParam(required = false) BillingStatus billing,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "10") @Min(1) @Max(50) int size) {
        return adminUserService.findAll(new UserFilter(q, role, status, trust, plan, billing), page, size);
    }

    @GetMapping("/stats")
    @PreAuthorize("hasAuthority('USERS_VIEW')")
    public UserStatsResponse stats() {
        return adminUserService.stats();
    }

    // The admin id comes from the login, never from the body
    @PatchMapping("/{id:\\d+}/status")
    @PreAuthorize("hasAuthority('USERS_MANAGE')")
    public AdminUserResponse changeStatus(@AuthenticationPrincipal Long adminId, @PathVariable Long id,
                                          @RequestBody UserStatusRequest request) {
        return adminUserService.changeStatus(adminId, id, request);
    }
}
