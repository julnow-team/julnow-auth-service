package com.julnow.auth.controller;

import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.julnow.auth.model.dto.response.PageResponse;
import com.julnow.auth.model.dto.response.payment.AdminInvoiceDetailResponse;
import com.julnow.auth.model.dto.response.payment.AdminInvoiceResponse;
import com.julnow.auth.model.dto.response.payment.InvoiceStatsResponse;
import com.julnow.auth.model.payment.InvoiceStatus;
import com.julnow.auth.model.subscription.PlanFilter;
import com.julnow.auth.model.user.Permission;
import com.julnow.auth.service.service.AdminAuthService;
import com.julnow.auth.service.service.AdminInvoiceService;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

// Payment history, read only. SecurityConfig already asks for the ADMIN role here
@RestController
@RequestMapping("/api/admin/auth/invoices")
public class AdminInvoiceController {

    private final AdminAuthService adminAuthService;
    private final AdminInvoiceService adminInvoiceService;

    public AdminInvoiceController(AdminAuthService adminAuthService, AdminInvoiceService adminInvoiceService) {
        this.adminAuthService = adminAuthService;
        this.adminInvoiceService = adminInvoiceService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('PAYMENTS_VIEW')")
    public PageResponse<AdminInvoiceResponse> findAll(
            @AuthenticationPrincipal Long adminId,
            @RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) InvoiceStatus status,
            @RequestParam(required = false) PlanFilter plan,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "10") @Min(1) @Max(50) int size) {
        adminAuthService.checkPermission(adminId, Permission.PAYMENTS_VIEW);
        return adminInvoiceService.findAll(q, status, plan, from, to, page, size);
    }

    @GetMapping("/stats")
    @PreAuthorize("hasAuthority('PAYMENTS_VIEW')")
    public InvoiceStatsResponse stats(
            @AuthenticationPrincipal Long adminId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        adminAuthService.checkPermission(adminId, Permission.PAYMENTS_VIEW);
        return adminInvoiceService.stats(from, to);
    }

    @GetMapping("/{id:\\d+}")
    @PreAuthorize("hasAuthority('PAYMENTS_VIEW')")
    public AdminInvoiceDetailResponse find(@AuthenticationPrincipal Long adminId, @PathVariable Long id) {
        adminAuthService.checkPermission(adminId, Permission.PAYMENTS_VIEW);
        return adminInvoiceService.find(id);
    }
}
