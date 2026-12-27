package com.julnow.auth.model.dto.response.user;

import java.time.Instant;

import com.julnow.auth.model.subscription.SubscriptionStatus;

public record UserPlanResponse(
        String code,
        String name,
        SubscriptionStatus status,
        Instant endsAt,
        Instant graceUntil,
        boolean cancelAtPeriodEnd) {
}
