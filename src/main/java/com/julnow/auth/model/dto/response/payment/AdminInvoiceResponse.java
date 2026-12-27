package com.julnow.auth.model.dto.response.payment;

import java.math.BigDecimal;
import java.time.Instant;

import com.julnow.auth.model.payment.CardBrand;
import com.julnow.auth.model.payment.InvoiceListItem;
import com.julnow.auth.model.payment.InvoiceStatus;
import com.julnow.auth.model.payment.PaymentFailure;
import com.julnow.auth.model.payment.PaymentStatus;

// One item of GET /api/admin/auth/invoices
public record AdminInvoiceResponse(
        Long id,
        Owner owner,
        Long subscriptionId,
        String planCode,
        BigDecimal amount,
        InvoiceStatus status,
        int attemptCount,
        Instant createdAt,
        Instant paidAt,
        LastPayment lastPayment) {

    public record Owner(Long id, String fullName) {
    }

    public record LastPayment(PaymentStatus status, PaymentFailure failureCode, CardBrand brand, String last4) {
    }

    public static AdminInvoiceResponse from(InvoiceListItem item) {
        LastPayment last = item.getLastStatus() == null ? null : new LastPayment(item.getLastStatus(),
                item.getLastFailureCode(), item.getLastBrand(), item.getLastLast4());
        return new AdminInvoiceResponse(item.getId(), new Owner(item.getOwnerId(), item.getOwnerName()),
                item.getSubscriptionId(), item.getPlanCode(), item.getAmount(), item.getStatus(),
                item.getAttemptCount(), item.getCreatedAt(), item.getPaidAt(), last);
    }
}
