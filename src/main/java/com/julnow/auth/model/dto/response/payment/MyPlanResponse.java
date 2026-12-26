package com.julnow.auth.model.dto.response.payment;

import java.time.Instant;

import com.julnow.auth.model.subscription.Subscription;
import com.julnow.auth.model.subscription.SubscriptionStatus;

public record MyPlanResponse(
        String planCode,
        SubscriptionStatus status,
        Instant startedAt,
        Instant endsAt,
        int listingLimit,
        Instant graceUntil,
        boolean cancelAtPeriodEnd) {

    public static MyPlanResponse from(Subscription subscription, int listingLimit) {
        return new MyPlanResponse(subscription.getPlanCode(), subscription.getStatus(), subscription.getStartedAt(),
                subscription.getCurrentPeriodEnd(), listingLimit, subscription.getGraceUntil(),
                subscription.isCancelAtPeriodEnd());
    }
}
