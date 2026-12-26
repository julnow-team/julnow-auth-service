package com.julnow.auth.service.serviceImpl;

import java.time.Clock;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.julnow.auth.common.ApiException;
import com.julnow.auth.mapper.subscription.PlanMapper;
import com.julnow.auth.mapper.subscription.SubscriptionMapper;
import com.julnow.auth.mapper.user.UserMapper;
import com.julnow.auth.model.dto.response.payment.MyPlanResponse;
import com.julnow.auth.model.dto.response.payment.OwnerPlanResponse;
import com.julnow.auth.model.dto.response.payment.PlanListResponse;
import com.julnow.auth.model.dto.response.payment.PlanResponse;
import com.julnow.auth.model.subscription.Subscription;
import com.julnow.auth.service.service.SubscriptionService;

@Service
public class SubscriptionServiceImpl implements SubscriptionService {

    private final SubscriptionMapper subscriptionMapper;
    private final PlanMapper planMapper;
    private final UserMapper userMapper;
    private final Clock clock;

    public SubscriptionServiceImpl(SubscriptionMapper subscriptionMapper, PlanMapper planMapper,
                                   UserMapper userMapper, Clock clock) {
        this.subscriptionMapper = subscriptionMapper;
        this.planMapper = planMapper;
        this.userMapper = userMapper;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public PlanListResponse findPlans() {
        return new PlanListResponse(planMapper.findAll().stream().map(PlanResponse::from).toList());
    }

    @Override
    @Transactional(readOnly = true)
    public MyPlanResponse findMine(Long userId) {
        AccountCheck.checkOwner(userMapper.findById(userId));
        Subscription subscription = subscriptionMapper.findByUserId(userId).orElseThrow();
        return MyPlanResponse.from(subscription, listingLimit(subscription));
    }

    // Locks the user first, the same order as a payment
    @Override
    @Transactional
    public MyPlanResponse setCancelAtPeriodEnd(Long userId, boolean cancel) {
        AccountCheck.checkOwner(userMapper.findByIdForUpdate(userId));
        Subscription subscription = subscriptionMapper.findByUserIdForUpdate(userId).orElseThrow();
        if (!subscription.isRunning(clock.instant())) {
            throw new ApiException(HttpStatus.CONFLICT, "SUBSCRIPTION_NOT_RUNNING", "The plan is not running");
        }
        subscription.setCancelAtPeriodEnd(cancel);
        subscriptionMapper.updateCancel(subscription);
        return MyPlanResponse.from(subscription, listingLimit(subscription));
    }

    @Override
    @Transactional(readOnly = true)
    public OwnerPlanResponse findForOwner(Long ownerId) {
        return subscriptionMapper.findByUserId(ownerId)
                .map(subscription -> OwnerPlanResponse.from(subscription, listingLimit(subscription)))
                .orElseGet(() -> OwnerPlanResponse.none(ownerId));
    }

    private int listingLimit(Subscription subscription) {
        if (!subscription.hasListingLimit(clock.instant())) {
            return 0;
        }
        return planMapper.findByCode(subscription.getPlanCode()).orElseThrow().getMaxActiveListings();
    }
}
