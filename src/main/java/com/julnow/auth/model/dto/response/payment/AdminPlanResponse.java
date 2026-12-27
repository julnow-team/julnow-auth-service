package com.julnow.auth.model.dto.response.payment;

import java.math.BigDecimal;

import com.julnow.auth.model.subscription.Plan;

public record AdminPlanResponse(String code, String name, BigDecimal priceMonthly, int listingLimit, int trialDays,
                                long subscribers) {

    public static AdminPlanResponse from(Plan plan, long subscribers) {
        return new AdminPlanResponse(plan.getCode(), plan.getName(), plan.getPriceMonthly(),
                plan.getMaxActiveListings(), plan.getTrialDays(), subscribers);
    }
}
