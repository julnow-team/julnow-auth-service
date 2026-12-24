package com.julnow.auth.model.dto.response.payment;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import com.julnow.auth.model.payment.Invoice;
import com.julnow.auth.model.payment.InvoiceStatus;
import com.julnow.auth.model.payment.Payment;

public record InvoiceDetailResponse(
        Long id,
        String planCode,
        BigDecimal amount,
        InvoiceStatus status,
        LocalDate periodStart,
        LocalDate periodEnd,
        Instant createdAt,
        Instant paidAt,
        List<PaymentResponse> payments) {

    public static InvoiceDetailResponse from(Invoice invoice, List<Payment> payments) {
        return new InvoiceDetailResponse(invoice.getId(), invoice.getPlanCode(), invoice.getAmount(),
                invoice.getStatus(), invoice.getPeriodStart(), invoice.getPeriodEnd(), invoice.getCreatedAt(),
                invoice.getPaidAt(), payments.stream().map(PaymentResponse::from).toList());
    }
}
