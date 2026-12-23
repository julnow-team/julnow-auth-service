package com.julnow.auth.model.dto.response.stats;

import java.time.Instant;

import com.julnow.auth.model.dto.response.user.PaidStatResponse;
import com.julnow.auth.model.dto.response.user.StatResponse;

// GET /api/admin/auth/stats, see docs/api-contract.md "Overview (T50)"
public record AuthStatsResponse(
        String range,
        Instant asOf,
        StatResponse totalUsers,
        PaidStatResponse paidSubscriptions,
        SubscriptionHealthResponse subscriptionHealth,
        OwnerJourneyResponse ownerJourney) {
}
