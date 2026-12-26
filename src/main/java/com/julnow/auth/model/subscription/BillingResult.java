package com.julnow.auth.model.subscription;

// What the billing job did with one owner
public enum BillingResult {
    CHARGED,
    // The card failed or there is no card
    FAILED,
    EXPIRED,
    // Nothing to do, for example another run was faster
    SKIPPED
}
