package com.julnow.auth.model.dto.response.payment;

import java.math.BigDecimal;

import com.julnow.auth.model.subscription.Plan;

public record PlanResponse(String code, String name, BigDecimal priceMonthly, int listingLimit, int trialDays) {

    public static PlanResponse from(Plan plan) {
        return new PlanResponse(plan.getCode(), plan.getName(), plan.getPriceMonthly(), plan.getMaxActiveListings(),
                plan.getTrialDays());
    }
}
