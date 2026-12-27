package com.julnow.auth.model.subscription;

import java.math.BigDecimal;
import java.time.Instant;

// One line of the history of a subscription, from invoices, payments or audit_logs
public class SubscriptionEvent {

    private String type;

    private Instant at;

    private BigDecimal amount;

    private String failureCode;

    private Long invoiceId;

    // Only admin actions have a name and a detail
    private boolean adminAction;

    private String adminName;

    private String detail;

    protected SubscriptionEvent() {
    }

    public String getType() {
        return type;
    }

    public Instant getAt() {
        return at;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getFailureCode() {
        return failureCode;
    }

    public Long getInvoiceId() {
        return invoiceId;
    }

    public boolean isAdminAction() {
        return adminAction;
    }

    public String getAdminName() {
        return adminName;
    }

    public String getDetail() {
        return detail;
    }
}
