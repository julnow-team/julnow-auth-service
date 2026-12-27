package com.julnow.auth.model.user;

import java.time.Instant;

import com.julnow.auth.model.subscription.BillingStatus;
import com.julnow.auth.model.subscription.SubscriptionStatus;

// One row of the admin users list. It has no password hash, so the list never loads it
public class UserListItem {

    private Long id;

    private String fullName;

    private String email;

    private String phone;

    private String avatarUrl;

    private Role role;

    private UserStatus status;

    // Null for admins
    private UserTrust trust;

    // The plan fields are null when the user has no subscription
    private String planCode;

    private String planName;

    private SubscriptionStatus planStatus;

    private Instant planEndsAt;

    private Instant planGraceUntil;

    private boolean planCancelAtPeriodEnd;

    // Null when there is no invoice
    private BillingStatus billing;

    private Instant lastLoginAt;

    private Instant createdAt;

    protected UserListItem() {
    }

    public Long getId() {
        return id;
    }

    public String getFullName() {
        return fullName;
    }

    public String getEmail() {
        return email;
    }

    public String getPhone() {
        return phone;
    }

    public String getAvatarUrl() {
        return avatarUrl;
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

    public String getPlanCode() {
        return planCode;
    }

    public String getPlanName() {
        return planName;
    }

    public SubscriptionStatus getPlanStatus() {
        return planStatus;
    }

    public Instant getPlanEndsAt() {
        return planEndsAt;
    }

    public Instant getPlanGraceUntil() {
        return planGraceUntil;
    }

    public boolean isPlanCancelAtPeriodEnd() {
        return planCancelAtPeriodEnd;
    }

    public BillingStatus getBilling() {
        return billing;
    }

    public Instant getLastLoginAt() {
        return lastLoginAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
