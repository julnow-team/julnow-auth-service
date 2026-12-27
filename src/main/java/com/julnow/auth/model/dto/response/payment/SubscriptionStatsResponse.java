package com.julnow.auth.model.dto.response.payment;

import java.math.BigDecimal;
import java.time.Instant;

public record SubscriptionStatsResponse(
        Instant asOf,
        long all,
        long healthy,
        long needsAction,
        long active,
        long onTrial,
        Late late,
        long renewalsNext7Days,
        BigDecimal collectedLast30Days) {

    public record Late(long count, BigDecimal amountAtRisk) {
    }
}
