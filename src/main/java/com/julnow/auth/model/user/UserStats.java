package com.julnow.auth.model.user;

// User counts for the admin cards. "Before" is the users that are older than the given time
public class UserStats {

    private long total;

    private long totalBefore;

    private long tenants;

    private long tenantsBefore;

    private long owners;

    private long ownersBefore;

    private long paid;

    private long onTrial;

    private long late;

    private long suspended;

    protected UserStats() {
    }

    public long getTotal() {
        return total;
    }

    public long getTotalBefore() {
        return totalBefore;
    }

    public long getTenants() {
        return tenants;
    }

    public long getTenantsBefore() {
        return tenantsBefore;
    }

    public long getOwners() {
        return owners;
    }

    public long getOwnersBefore() {
        return ownersBefore;
    }

    public long getPaid() {
        return paid;
    }

    public long getOnTrial() {
        return onTrial;
    }

    public long getLate() {
        return late;
    }

    public long getSuspended() {
        return suspended;
    }
}
