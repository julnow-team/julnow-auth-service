package com.julnow.auth.model.dto.response.payment;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import com.julnow.auth.model.payment.Invoice;
import com.julnow.auth.model.payment.InvoiceStatus;

public record InvoiceResponse(
        Long id,
        String planCode,
        BigDecimal amount,
        InvoiceStatus status,
        LocalDate periodStart,
        LocalDate periodEnd,
        Instant createdAt,
        Instant paidAt) {

    public static InvoiceResponse from(Invoice invoice) {
        return new InvoiceResponse(invoice.getId(), invoice.getPlanCode(), invoice.getAmount(), invoice.getStatus(),
                invoice.getPeriodStart(), invoice.getPeriodEnd(), invoice.getCreatedAt(), invoice.getPaidAt());
    }
}
