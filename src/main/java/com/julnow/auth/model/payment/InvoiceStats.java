package com.julnow.auth.model.payment;

import java.math.BigDecimal;

// The cards of the admin payment history
public class InvoiceStats {

    private BigDecimal collected;

    private long paidCount;

    private long pendingCount;

    private long failedCount;

    protected InvoiceStats() {
    }

    public BigDecimal getCollected() {
        return collected;
    }

    public long getPaidCount() {
        return paidCount;
    }

    public long getPendingCount() {
        return pendingCount;
    }

    public long getFailedCount() {
        return failedCount;
    }
}
