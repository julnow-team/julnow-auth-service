package com.julnow.auth.controller;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.julnow.auth.model.dto.request.payment.CheckoutRequest;
import com.julnow.auth.model.dto.request.payment.PayRequest;
import com.julnow.auth.model.dto.response.PageResponse;
import com.julnow.auth.model.dto.response.payment.InvoiceDetailResponse;
import com.julnow.auth.model.dto.response.payment.InvoiceResponse;
import com.julnow.auth.model.dto.response.payment.MyPlanResponse;
import com.julnow.auth.model.dto.response.payment.PayResponse;
import com.julnow.auth.model.dto.response.payment.PlanListResponse;
import com.julnow.auth.service.service.InvoiceService;
import com.julnow.auth.service.service.SubscriptionService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

// The user id always comes from the token, the service checks the role
@RestController
@RequestMapping("/api/subscriptions")
public class SubscriptionController {

    private final InvoiceService invoiceService;
    private final SubscriptionService subscriptionService;

    public SubscriptionController(InvoiceService invoiceService, SubscriptionService subscriptionService) {
        this.invoiceService = invoiceService;
        this.subscriptionService = subscriptionService;
    }

    // Every logged in user, a tenant sees the plans before the upgrade
    @GetMapping("/plans")
    public PlanListResponse plans() {
        return subscriptionService.findPlans();
    }

    @GetMapping("/me")
    public MyPlanResponse me(@AuthenticationPrincipal Long userId) {
        return subscriptionService.findMine(userId);
    }

    @PostMapping("/cancel")
    public MyPlanResponse cancel(@AuthenticationPrincipal Long userId) {
        return subscriptionService.setCancelAtPeriodEnd(userId, true);
    }

    @PostMapping("/resume")
    public MyPlanResponse resume(@AuthenticationPrincipal Long userId) {
        return subscriptionService.setCancelAtPeriodEnd(userId, false);
    }

    @PostMapping("/checkout")
    public InvoiceResponse checkout(@AuthenticationPrincipal Long userId, @RequestBody CheckoutRequest request) {
        return invoiceService.checkout(userId, request.planCode());
    }

    @PostMapping("/invoices/{id:\\d+}/pay")
    public PayResponse pay(@AuthenticationPrincipal Long userId, @PathVariable Long id,
                           @Valid @RequestBody PayRequest request) {
        return invoiceService.pay(userId, id, request.paymentMethodId());
    }

    @GetMapping("/invoices")
    public PageResponse<InvoiceResponse> invoices(
            @AuthenticationPrincipal Long userId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "10") @Min(1) @Max(50) int size) {
        return invoiceService.findAll(userId, page, size);
    }

    @GetMapping("/invoices/{id:\\d+}")
    public InvoiceDetailResponse invoice(@AuthenticationPrincipal Long userId, @PathVariable Long id) {
        return invoiceService.find(userId, id);
    }
}
