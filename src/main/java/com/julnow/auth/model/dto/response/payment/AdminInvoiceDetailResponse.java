package com.julnow.auth.model.dto.response.payment;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import com.julnow.auth.model.payment.InvoiceListItem;
import com.julnow.auth.model.payment.InvoiceStatus;
import com.julnow.auth.model.payment.Payment;

// The invoice of the owner endpoint, plus the subscription, the late days and the owner
public record AdminInvoiceDetailResponse(
        Long id,
        String planCode,
        BigDecimal amount,
        InvoiceStatus status,
        LocalDate periodStart,
        LocalDate periodEnd,
        Instant createdAt,
        Instant paidAt,
        List<PaymentResponse> payments,
        Long subscriptionId,
        int attemptCount,
        Owner owner) {

    public record Owner(Long id, String fullName, String email) {
    }

    public static AdminInvoiceDetailResponse from(InvoiceListItem item, List<Payment> payments) {
        return new AdminInvoiceDetailResponse(item.getId(), item.getPlanCode(), item.getAmount(), item.getStatus(),
                item.getPeriodStart(), item.getPeriodEnd(), item.getCreatedAt(), item.getPaidAt(),
                payments.stream().map(PaymentResponse::from).toList(), item.getSubscriptionId(),
                item.getAttemptCount(), new Owner(item.getOwnerId(), item.getOwnerName(), item.getOwnerEmail()));
    }
}
