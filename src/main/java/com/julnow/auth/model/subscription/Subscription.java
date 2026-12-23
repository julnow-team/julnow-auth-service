package com.julnow.auth.model.subscription;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

// One row per owner. A payment moves the same row
public class Subscription {

    // Days to pay after the period ends, before the listings are paused
    public static final int GRACE_DAYS = 3;

    private Long id;

    private Long userId;

    private String planCode;

    private SubscriptionStatus status;

    private Instant startedAt;

    private Instant currentPeriodEnd;

    protected Subscription() {
    }

    public static Subscription trial(Long userId, Plan plan, Instant now) {
        Subscription subscription = new Subscription();
        subscription.userId = userId;
        subscription.planCode = plan.getCode();
        subscription.status = SubscriptionStatus.TRIALING;
        subscription.startedAt = now;
        subscription.currentPeriodEnd = now.plus(plan.getTrialDays(), ChronoUnit.DAYS);
        return subscription;
    }

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public String getPlanCode() {
        return planCode;
    }

    public SubscriptionStatus getStatus() {
        return status;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getCurrentPeriodEnd() {
        return currentPeriodEnd;
    }
}
