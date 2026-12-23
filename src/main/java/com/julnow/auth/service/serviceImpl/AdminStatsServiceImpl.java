package com.julnow.auth.service.serviceImpl;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.julnow.auth.mapper.user.AdminUserMapper;
import com.julnow.auth.model.dto.response.stats.AuthStatsResponse;
import com.julnow.auth.model.dto.response.stats.OwnerJourneyResponse;
import com.julnow.auth.model.dto.response.stats.PlanCountResponse;
import com.julnow.auth.model.dto.response.stats.SubscriptionHealthResponse;
import com.julnow.auth.model.dto.response.user.PaidStatResponse;
import com.julnow.auth.model.dto.response.user.StatResponse;
import com.julnow.auth.model.user.OverviewStats;
import com.julnow.auth.model.user.UserStats;
import com.julnow.auth.service.service.AdminStatsService;

@Service
public class AdminStatsServiceImpl implements AdminStatsService {

    private final AdminUserMapper adminUserMapper;
    private final Clock clock;

    public AdminStatsServiceImpl(AdminUserMapper adminUserMapper, Clock clock) {
        this.adminUserMapper = adminUserMapper;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public AuthStatsResponse stats() {
        Instant now = clock.instant();
        Instant since = now.minus(30, ChronoUnit.DAYS);
        // Same query as users/stats, so both pages show the same numbers
        UserStats users = adminUserMapper.countStats(since);
        OverviewStats overview = adminUserMapper.countOverview(since, now, now.plus(7, ChronoUnit.DAYS));
        List<PlanCountResponse> plans = adminUserMapper.countPlans().stream()
                .map(PlanCountResponse::from)
                .toList();
        return new AuthStatsResponse("30d", now,
                StatResponse.of(users.getTotal(), users.getTotalBefore()),
                new PaidStatResponse(users.getPaid(), null, users.getOnTrial()),
                new SubscriptionHealthResponse(plans, users.getLate(), overview.getTrialsEnding()),
                new OwnerJourneyResponse(overview.getSignups(), overview.getStartedTrial()));
    }
}
