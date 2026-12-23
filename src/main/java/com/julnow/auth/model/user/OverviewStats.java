package com.julnow.auth.model.user;

// The Overview counts that users/stats does not have
public class OverviewStats {

    private long signups;

    private long startedTrial;

    private long trialsEnding;

    protected OverviewStats() {
    }

    public long getSignups() {
        return signups;
    }

    public long getStartedTrial() {
        return startedTrial;
    }

    public long getTrialsEnding() {
        return trialsEnding;
    }
}
