package com.julnow.auth.controller;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.julnow.auth.model.dto.request.payment.PaymentMethodRequest;
import com.julnow.auth.model.dto.response.payment.PaymentMethodListResponse;
import com.julnow.auth.model.dto.response.payment.PaymentMethodResponse;
import com.julnow.auth.service.service.PaymentMethodService;

import jakarta.validation.Valid;

// The test cards of an owner. The user id always comes from the token, the service checks the role
@RestController
@RequestMapping("/api/auth/me/payment-methods")
public class PaymentMethodController {

    private final PaymentMethodService paymentMethodService;

    public PaymentMethodController(PaymentMethodService paymentMethodService) {
        this.paymentMethodService = paymentMethodService;
    }

    @GetMapping
    public PaymentMethodListResponse findAll(@AuthenticationPrincipal Long userId) {
        return paymentMethodService.findAll(userId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PaymentMethodResponse add(@AuthenticationPrincipal Long userId,
                                     @Valid @RequestBody PaymentMethodRequest request) {
        return paymentMethodService.add(userId, request);
    }

    @PutMapping("/{id:\\d+}/default")
    public PaymentMethodResponse setDefault(@AuthenticationPrincipal Long userId, @PathVariable Long id) {
        return paymentMethodService.setDefault(userId, id);
    }

    @DeleteMapping("/{id:\\d+}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal Long userId, @PathVariable Long id) {
        paymentMethodService.delete(userId, id);
    }
}
