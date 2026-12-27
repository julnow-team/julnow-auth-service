package com.julnow.auth.model.subscription;

import java.math.BigDecimal;

// The cards of the admin subscriptions page
public class SubscriptionStats {

    private long all;

    private long healthy;

    private long needsAction;

    private long active;

    private long onTrial;

    private long late;

    private BigDecimal amountAtRisk;

    private long renewals;

    protected SubscriptionStats() {
    }

    public long getAll() {
        return all;
    }

    public long getHealthy() {
        return healthy;
    }

    public long getNeedsAction() {
        return needsAction;
    }

    public long getActive() {
        return active;
    }

    public long getOnTrial() {
        return onTrial;
    }

    public long getLate() {
        return late;
    }

    public BigDecimal getAmountAtRisk() {
        return amountAtRisk;
    }

    public long getRenewals() {
        return renewals;
    }
}
