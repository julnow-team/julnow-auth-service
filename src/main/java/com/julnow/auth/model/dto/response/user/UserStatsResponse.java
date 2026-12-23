package com.julnow.auth.model.dto.response.user;

import java.time.Instant;

// GET /api/admin/users/stats, see docs/api-contract.md "Users (T37)"
public record UserStatsResponse(
        Instant asOf,
        StatResponse totalUsers,
        StatResponse tenants,
        StatResponse owners,
        PaidStatResponse paidSubscriptions,
        LateStatResponse lateOwners,
        long suspendedUsers) {
}
