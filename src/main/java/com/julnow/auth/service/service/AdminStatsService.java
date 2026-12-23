package com.julnow.auth.service.service;

import com.julnow.auth.model.dto.response.stats.AuthStatsResponse;

// The auth numbers of the Overview page. See docs/api-contract.md "Overview (T50)"
public interface AdminStatsService {

    // GET /api/admin/auth/stats
    AuthStatsResponse stats();
}
