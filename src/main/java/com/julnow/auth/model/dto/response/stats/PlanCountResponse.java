package com.julnow.auth.model.dto.response.stats;

import java.math.BigDecimal;

import com.julnow.auth.model.subscription.PlanCount;

public record PlanCountResponse(
        String code,
        BigDecimal price,
        long count) {

    public static PlanCountResponse from(PlanCount plan) {
        return new PlanCountResponse(plan.getCode(), plan.getPrice(), plan.getCount());
    }
}
