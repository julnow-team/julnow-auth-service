package com.julnow.auth.model.subscription;

// Comes from the last invoice of the subscription, see AdminUserMapper.xml
public enum BillingStatus {
    PAID,
    UNPAID,
    PAST_DUE,
    FAILED
}
