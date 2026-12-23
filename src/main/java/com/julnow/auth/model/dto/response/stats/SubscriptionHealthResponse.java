package com.julnow.auth.model.dto.response.stats;

import java.util.List;

public record SubscriptionHealthResponse(
        List<PlanCountResponse> plans,
        long lateOwners,
        long trialsEndingNext7Days) {
}
