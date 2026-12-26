package com.julnow.auth.model.subscription;

// What the billing job did with one trial
public enum TrialEndResult {
    CHARGED,
    FAILED,
    EXPIRED,
    // Nothing to do, for example another run was faster
    SKIPPED
}
