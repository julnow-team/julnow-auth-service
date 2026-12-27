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

    // Late days that the billing job has done (1 to 3). The taps of the owner don't count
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

    public boolean isFor(Plan plan) {
        return planCode.equals(plan.getCode()) && amount.compareTo(plan.getPriceMonthly()) == 0;
    }

    public void setPeriod(Instant start) {
        periodStart = LocalDate.ofInstant(start, ZoneOffset.UTC);
        periodEnd = LocalDate.ofInstant(start.plus(Subscription.PERIOD_DAYS, ChronoUnit.DAYS), ZoneOffset.UTC);
    }

    public void markDayDone(int lateDay) {
        attemptCount = lateDay + 1;
    }

    public void markPaid(Instant now) {
        status = InvoiceStatus.PAID;
        paidAt = now;
    }

    // Closed after the job tried to charge it, the plan ended because it was not paid
    public boolean isFailedLate() {
        return status == InvoiceStatus.FAILED && attemptCount >= 1;
    }

    // Closed without a payment
    public void markFailed() {
        status = InvoiceStatus.FAILED;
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
