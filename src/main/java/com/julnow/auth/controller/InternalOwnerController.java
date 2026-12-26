package com.julnow.auth.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import com.julnow.auth.model.dto.response.payment.OwnerPlanResponse;
import com.julnow.auth.service.service.SubscriptionService;

// Only for other services, with the X-Internal-Secret header. The gateway has no route to /internal
@RestController
public class InternalOwnerController {

    private final SubscriptionService subscriptionService;

    public InternalOwnerController(SubscriptionService subscriptionService) {
        this.subscriptionService = subscriptionService;
    }

    @GetMapping("/internal/owners/{id:\\d+}/plan")
    public OwnerPlanResponse plan(@PathVariable Long id) {
        return subscriptionService.findForOwner(id);
    }
}
