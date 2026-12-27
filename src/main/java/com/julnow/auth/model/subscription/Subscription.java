package com.julnow.auth.model.subscription;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import com.julnow.auth.model.audit.AuditAction;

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

    // Only a late plan (PAST_DUE) has it
    private Instant graceUntil;

    private boolean cancelAtPeriodEnd;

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

    // After the trial or paid days that are left, so no day is lost.
    // A late plan starts on its first late day, because the listings stayed online
    public Instant nextPeriodStart(Instant now) {
        if (isInGrace(now)) {
            return firstLateDay();
        }
        return isRunning(now) ? currentPeriodEnd : now;
    }

    public boolean isRunning(Instant now) {
        return (status == SubscriptionStatus.TRIALING || status == SubscriptionStatus.ACTIVE)
                && currentPeriodEnd.isAfter(now);
    }

    // The billing job still has to renew or end it
    public boolean isPeriodOver(Instant now) {
        return (status == SubscriptionStatus.TRIALING || status == SubscriptionStatus.ACTIVE)
                && !currentPeriodEnd.isAfter(now);
    }

    public boolean isLate() {
        return status == SubscriptionStatus.PAST_DUE;
    }

    public boolean isInGrace(Instant now) {
        return isLate() && graceUntil != null && graceUntil.isAfter(now);
    }

    // The owner keeps the limit in the late days, and while a renewal waits for the billing job
    public boolean hasListingLimit(Instant now) {
        boolean waitsForRenewal = status == SubscriptionStatus.ACTIVE && !cancelAtPeriodEnd
                && currentPeriodEnd.plus(GRACE_DAYS, ChronoUnit.DAYS).isAfter(now);
        return isRunning(now) || isInGrace(now) || waitsForRenewal;
    }

    // 0 on the day of the first failed charge
    public int lateDay(Instant now) {
        return (int) ChronoUnit.DAYS.between(firstLateDay(), now);
    }

    // The plan the billing job charges. A trial never turns into PRO by itself
    public String renewalPlanCode() {
        return Plan.TRIAL.equals(planCode) ? Plan.STARTER : planCode;
    }

    // What an admin can do now, see the table in docs/api-contract.md "Admin actions".
    // Nothing when the period or the grace is over and the billing job did not run yet
    public List<AuditAction> allowedAdminActions(boolean ownerSuspended, boolean endedLate, Instant now) {
        if (ownerSuspended) {
            return List.of();
        }
        if (isRunning(now)) {
            return cancelAtPeriodEnd ? List.of()
                    : List.of(AuditAction.CHANGE_PLAN, AuditAction.CANCEL_SUBSCRIPTION);
        }
        if (isInGrace(now)) {
            return List.of(AuditAction.RETRY_PAYMENT, AuditAction.EXTEND_GRACE);
        }
        if (status == SubscriptionStatus.EXPIRED && endedLate) {
            return List.of(AuditAction.REACTIVATE_SUBSCRIPTION);
        }
        return List.of();
    }

    public void markLate(Instant now) {
        status = SubscriptionStatus.PAST_DUE;
        graceUntil = now.plus(GRACE_DAYS, ChronoUnit.DAYS);
    }

    public void setCancelAtPeriodEnd(boolean cancel) {
        cancelAtPeriodEnd = cancel;
    }

    private Instant firstLateDay() {
        return graceUntil.minus(GRACE_DAYS, ChronoUnit.DAYS);
    }

    public void activate(String newPlanCode, Instant periodStart) {
        planCode = newPlanCode;
        status = SubscriptionStatus.ACTIVE;
        currentPeriodEnd = periodStart.plus(PERIOD_DAYS, ChronoUnit.DAYS);
        graceUntil = null;
        cancelAtPeriodEnd = false;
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

    public Instant getGraceUntil() {
        return graceUntil;
    }

    public boolean isCancelAtPeriodEnd() {
        return cancelAtPeriodEnd;
    }
}
