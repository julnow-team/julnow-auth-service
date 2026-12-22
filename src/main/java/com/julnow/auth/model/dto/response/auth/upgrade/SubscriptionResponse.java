package com.julnow.auth.model.dto.response.auth.upgrade;

import java.time.Instant;

import com.julnow.auth.model.subscription.Subscription;
import com.julnow.auth.model.subscription.SubscriptionStatus;

public record SubscriptionResponse(String planCode, SubscriptionStatus status, Instant startedAt, Instant endsAt) {

    public static SubscriptionResponse from(Subscription subscription) {
        return new SubscriptionResponse(subscription.getPlanCode(), subscription.getStatus(),
                subscription.getStartedAt(), subscription.getCurrentPeriodEnd());
    }
}
