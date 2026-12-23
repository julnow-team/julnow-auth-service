package com.julnow.auth.model.user;

import com.julnow.auth.common.SearchText;
import com.julnow.auth.model.subscription.BillingStatus;
import com.julnow.auth.model.subscription.PlanFilter;

// Filters of the admin users list, null means no filter
public class UserFilter {

    // Ready for ILIKE
    private final String keyword;

    private final Role role;

    private final UserStatus status;

    private final UserTrust trust;

    private final PlanFilter plan;

    private final BillingStatus billing;

    public UserFilter(String q, Role role, UserStatus status, UserTrust trust, PlanFilter plan,
                      BillingStatus billing) {
        this.keyword = SearchText.escapeLike(SearchText.clean(q));
        this.role = role;
        this.status = status;
        this.trust = trust;
        this.plan = plan;
        this.billing = billing;
    }

    public String getKeyword() {
        return keyword;
    }

    public Role getRole() {
        return role;
    }

    public UserStatus getStatus() {
        return status;
    }

    public UserTrust getTrust() {
        return trust;
    }

    public PlanFilter getPlan() {
        return plan;
    }

    public boolean isWithoutPlan() {
        return plan == PlanFilter.NONE;
    }

    public BillingStatus getBilling() {
        return billing;
    }
}
