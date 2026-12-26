package com.julnow.auth.model.dto.response.payment;

import java.time.Instant;

import com.julnow.auth.model.subscription.Subscription;
import com.julnow.auth.model.subscription.SubscriptionStatus;

// GET /internal/owners/{id}/plan, only for other services. See docs/api-contract.md "Internal endpoints"
public record OwnerPlanResponse(
        Long ownerId,
        String planCode,
        SubscriptionStatus status,
        Instant endsAt,
        int listingLimit) {

    public static OwnerPlanResponse from(Subscription subscription, int listingLimit) {
        return new OwnerPlanResponse(subscription.getUserId(), subscription.getPlanCode(), subscription.getStatus(),
                subscription.getCurrentPeriodEnd(), listingLimit);
    }

    public static OwnerPlanResponse none(Long ownerId) {
        return new OwnerPlanResponse(ownerId, null, null, null, 0);
    }
}
