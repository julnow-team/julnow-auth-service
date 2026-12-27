package com.julnow.auth.model.dto.response.user;

import java.time.Instant;

import com.julnow.auth.model.subscription.BillingStatus;
import com.julnow.auth.model.user.Role;
import com.julnow.auth.model.user.UserListItem;
import com.julnow.auth.model.user.UserStatus;
import com.julnow.auth.model.user.UserTrust;

// One item of GET /api/admin/users, see docs/api-contract.md "Users (T37)"
public record AdminUserResponse(
        Long id,
        String fullName,
        String email,
        String phone,
        String avatarUrl,
        Role role,
        UserStatus status,
        UserTrust trust,
        UserPlanResponse plan,
        BillingStatus billing,
        Instant lastLoginAt,
        Instant createdAt) {

    public static AdminUserResponse from(UserListItem user) {
        UserPlanResponse plan = user.getPlanCode() == null ? null
                : new UserPlanResponse(user.getPlanCode(), user.getPlanName(), user.getPlanStatus(),
                        user.getPlanEndsAt(), user.getPlanGraceUntil(), user.isPlanCancelAtPeriodEnd());
        return new AdminUserResponse(user.getId(), user.getFullName(), user.getEmail(), user.getPhone(),
                user.getAvatarUrl(), user.getRole(), user.getStatus(), user.getTrust(), plan, user.getBilling(),
                user.getLastLoginAt(), user.getCreatedAt());
    }
}
