package com.julnow.auth.service.serviceImpl;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.julnow.auth.common.ApiException;
import com.julnow.auth.mapper.subscription.PlanMapper;
import com.julnow.auth.mapper.subscription.SubscriptionMapper;
import com.julnow.auth.mapper.user.UserMapper;
import com.julnow.auth.model.dto.response.auth.upgrade.SubscriptionResponse;
import com.julnow.auth.model.dto.response.auth.upgrade.UpgradeResponse;
import com.julnow.auth.model.dto.response.auth.user.UserResponse;
import com.julnow.auth.model.subscription.Plan;
import com.julnow.auth.model.subscription.Subscription;
import com.julnow.auth.model.user.Role;
import com.julnow.auth.model.user.User;
import com.julnow.auth.model.user.UserStatus;
import com.julnow.auth.security.JwtService;
import com.julnow.auth.service.service.OwnerUpgradeService;

@Service
public class OwnerUpgradeServiceImpl implements OwnerUpgradeService {

    private final UserMapper userMapper;
    private final PlanMapper planMapper;
    private final SubscriptionMapper subscriptionMapper;
    private final JwtService jwtService;
    private final Clock clock;

    public OwnerUpgradeServiceImpl(UserMapper userMapper, PlanMapper planMapper,
                                   SubscriptionMapper subscriptionMapper, JwtService jwtService, Clock clock) {
        this.userMapper = userMapper;
        this.planMapper = planMapper;
        this.subscriptionMapper = subscriptionMapper;
        this.jwtService = jwtService;
        this.clock = clock;
    }

    // The user row is locked, so two calls at the same time can't both start a trial
    @Override
    @Transactional
    public UpgradeResponse upgrade(Long userId) {
        // Postgres keeps microseconds, the answer must have the saved time
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        User user = userMapper.findByIdForUpdate(userId)
                .filter(found -> found.getStatus() != UserStatus.DELETED)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Login is required"));
        checkCanUpgrade(user);

        Plan trial = planMapper.findByCode(Plan.TRIAL).orElseThrow();
        Subscription subscription = Subscription.trial(userId, trial, now);
        userMapper.updateRole(userId, Role.OWNER);
        subscriptionMapper.insert(subscription);

        User owner = userMapper.findById(userId).orElseThrow();
        return new UpgradeResponse(jwtService.issueAccessToken(userId, owner.getRole()),
                UserResponse.from(owner), SubscriptionResponse.from(subscription));
    }

    // The role comes from the database, the token can be old
    private void checkCanUpgrade(User user) {
        AccountCheck.checkNotSuspended(user);
        if (user.isAdmin()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Admins can't become owners");
        }
        if (user.getRole() == Role.OWNER || subscriptionMapper.existsByUserId(user.getId())) {
            throw new ApiException(HttpStatus.CONFLICT, "ALREADY_OWNER", "This account is already an owner");
        }
        if (!user.isEmailVerified()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "EMAIL_NOT_VERIFIED", "Verify your email first");
        }
    }
}
