package com.julnow.auth.model.subscription;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

// One row per owner. A payment moves the same row
public class Subscription {

    // Days to pay after the period ends, before the listings are paused
    public static final int GRACE_DAYS = 3;

    // Days of one payment
    public static final int PERIOD_DAYS = 30;

    // A paid plan can be renewed in its last days
    private static final int RENEW_DAYS = 3;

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

    // A paid period that is still running can only be renewed, and only near its end
    public boolean canCheckout(String newPlanCode, Instant now) {
        if (status != SubscriptionStatus.ACTIVE || !currentPeriodEnd.isAfter(now)) {
            return true;
        }
        return planCode.equals(newPlanCode) && !now.isBefore(currentPeriodEnd.minus(RENEW_DAYS, ChronoUnit.DAYS));
    }

    // After the trial or paid days that are left, so no day is lost
    public Instant nextPeriodStart(Instant now) {
        return isRunning(now) ? currentPeriodEnd : now;
    }

    public boolean isRunning(Instant now) {
        return (status == SubscriptionStatus.TRIALING || status == SubscriptionStatus.ACTIVE)
                && currentPeriodEnd.isAfter(now);
    }

    public boolean isTrialOver(Instant now) {
        return status == SubscriptionStatus.TRIALING && !currentPeriodEnd.isAfter(now);
    }

    public void activate(String newPlanCode, Instant periodStart) {
        planCode = newPlanCode;
        status = SubscriptionStatus.ACTIVE;
        currentPeriodEnd = periodStart.plus(PERIOD_DAYS, ChronoUnit.DAYS);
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
