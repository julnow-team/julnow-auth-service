package com.julnow.auth.model.payment;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

// An invoice with its owner and last payment, for the admin pages
public class InvoiceListItem {

    private Long id;

    private Long ownerId;

    private String ownerName;

    private String ownerEmail;

    private Long subscriptionId;

    private String planCode;

    private BigDecimal amount;

    private InvoiceStatus status;

    private int attemptCount;

    private LocalDate periodStart;

    private LocalDate periodEnd;

    private Instant createdAt;

    private Instant paidAt;

    // The last payment fields are null when the invoice was never charged
    private PaymentStatus lastStatus;

    private PaymentFailure lastFailureCode;

    private CardBrand lastBrand;

    private String lastLast4;

    protected InvoiceListItem() {
    }

    public Long getId() {
        return id;
    }

    public Long getOwnerId() {
        return ownerId;
    }

    public String getOwnerName() {
        return ownerName;
    }

    public String getOwnerEmail() {
        return ownerEmail;
    }

    public Long getSubscriptionId() {
        return subscriptionId;
    }

    public String getPlanCode() {
        return planCode;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public InvoiceStatus getStatus() {
        return status;
    }

    public int getAttemptCount() {
        return attemptCount;
    }

    public LocalDate getPeriodStart() {
        return periodStart;
    }

    public LocalDate getPeriodEnd() {
        return periodEnd;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getPaidAt() {
        return paidAt;
    }

    public PaymentStatus getLastStatus() {
        return lastStatus;
    }

    public PaymentFailure getLastFailureCode() {
        return lastFailureCode;
    }

    public CardBrand getLastBrand() {
        return lastBrand;
    }

    public String getLastLast4() {
        return lastLast4;
    }
}
