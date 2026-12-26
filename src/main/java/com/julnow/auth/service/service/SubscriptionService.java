package com.julnow.auth.service.service;

import com.julnow.auth.model.dto.response.payment.MyPlanResponse;
import com.julnow.auth.model.dto.response.payment.OwnerPlanResponse;
import com.julnow.auth.model.dto.response.payment.PlanListResponse;

public interface SubscriptionService {

    PlanListResponse findPlans();

    MyPlanResponse findMine(Long userId);

    // True: the plan stops at the end of the period, false: it renews again. Twice the same is fine
    MyPlanResponse setCancelAtPeriodEnd(Long userId, boolean cancel);

    // For listing-service. An unknown owner has limit 0
    OwnerPlanResponse findForOwner(Long ownerId);
}
