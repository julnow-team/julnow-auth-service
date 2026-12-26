package com.julnow.auth.model.payment;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;

import com.julnow.auth.model.subscription.Plan;
import com.julnow.auth.model.subscription.Subscription;

public class Invoice {

    private Long id;

    private Long subscriptionId;

    private String planCode;

    private BigDecimal amount;

    private InvoiceStatus status;

    // Charges of the billing job, not the ones of the owner
    private int attemptCount;

    private LocalDate periodStart;

    private LocalDate periodEnd;

    private Instant paidAt;

    private Instant createdAt;

    protected Invoice() {
    }

    public static Invoice pending(Long subscriptionId) {
        Invoice invoice = new Invoice();
        invoice.subscriptionId = subscriptionId;
        invoice.status = InvoiceStatus.PENDING;
        return invoice;
    }

    public void setPlan(Plan plan) {
        planCode = plan.getCode();
        amount = plan.getPriceMonthly();
    }

    public void setPeriod(Instant start) {
        periodStart = LocalDate.ofInstant(start, ZoneOffset.UTC);
        periodEnd = LocalDate.ofInstant(start.plus(Subscription.PERIOD_DAYS, ChronoUnit.DAYS), ZoneOffset.UTC);
    }

    public void countAttempt() {
        attemptCount++;
    }

    public void markPaid(Instant now) {
        status = InvoiceStatus.PAID;
        paidAt = now;
    }

    public Long getId() {
        return id;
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

    public Instant getPaidAt() {
        return paidAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
