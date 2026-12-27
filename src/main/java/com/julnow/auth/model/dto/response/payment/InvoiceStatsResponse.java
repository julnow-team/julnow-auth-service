package com.julnow.auth.model.dto.response.payment;

import java.math.BigDecimal;

import com.julnow.auth.model.payment.InvoiceStats;

public record InvoiceStatsResponse(BigDecimal collected, long paidCount, long pendingCount, long failedCount) {

    public static InvoiceStatsResponse from(InvoiceStats stats) {
        return new InvoiceStatsResponse(stats.getCollected(), stats.getPaidCount(), stats.getPendingCount(),
                stats.getFailedCount());
    }
}
