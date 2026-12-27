package com.julnow.auth.model.subscription;

import com.julnow.auth.common.SearchText;

// Filters of the admin subscriptions list, null means no filter
public class SubscriptionFilter {

    // Ready for ILIKE
    private final String keyword;

    private final SubscriptionHealth health;

    private final SubscriptionStatus status;

    private final PlanFilter plan;

    private final BillingStatus billing;

    public SubscriptionFilter(String q, SubscriptionHealth health, SubscriptionStatus status, PlanFilter plan,
                              BillingStatus billing) {
        this.keyword = SearchText.escapeLike(SearchText.clean(q));
        this.health = health;
        this.status = status;
        this.plan = plan;
        this.billing = billing;
    }

    public String getKeyword() {
        return keyword;
    }

    public SubscriptionHealth getHealth() {
        return health;
    }

    public SubscriptionStatus getStatus() {
        return status;
    }

    public PlanFilter getPlan() {
        return plan;
    }

    public BillingStatus getBilling() {
        return billing;
    }
}
