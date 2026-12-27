package com.julnow.auth.model.audit;

// audit_logs.action has no CHECK, this enum is the list
public enum AuditAction {
    SUSPEND_USER,
    REACTIVATE_USER,
    // Done by the user, so admin_id is the user too
    DELETE_ACCOUNT,
    // Admin actions on a subscription, also the allowedActions of its detail
    RETRY_PAYMENT,
    EXTEND_GRACE,
    CHANGE_PLAN,
    CANCEL_SUBSCRIPTION,
    REACTIVATE_SUBSCRIPTION
}
