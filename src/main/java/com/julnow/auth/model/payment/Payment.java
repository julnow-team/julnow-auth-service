package com.julnow.auth.model.payment;

import java.math.BigDecimal;
import java.time.Instant;

// One charge of an invoice
public class Payment {

    private Long id;

    private Long invoiceId;

    private BigDecimal amount;

    private PaymentStatus status;

    // Null when the charge worked
    private PaymentFailure failureCode;

    private CardBrand brand;

    private String last4;

    private String reference;

    private Instant createdAt;

    protected Payment() {
    }

    public static Payment of(Invoice invoice, PaymentMethod method, ChargeResult result) {
        Payment payment = new Payment();
        payment.invoiceId = invoice.getId();
        payment.amount = invoice.getAmount();
        payment.status = result.failure() == null ? PaymentStatus.SUCCEEDED : PaymentStatus.FAILED;
        payment.failureCode = result.failure();
        payment.brand = method.getBrand();
        payment.last4 = method.getLast4();
        payment.reference = result.reference();
        return payment;
    }

    public Long getId() {
        return id;
    }

    public Long getInvoiceId() {
        return invoiceId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public PaymentStatus getStatus() {
        return status;
    }

    public PaymentFailure getFailureCode() {
        return failureCode;
    }

    public CardBrand getBrand() {
        return brand;
    }

    public String getLast4() {
        return last4;
    }

    public String getReference() {
        return reference;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
