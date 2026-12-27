package com.julnow.auth.service.service;

import com.julnow.auth.model.dto.response.PageResponse;
import com.julnow.auth.model.dto.response.payment.AdminPlanListResponse;
import com.julnow.auth.model.dto.response.payment.AdminSubscriptionDetailResponse;
import com.julnow.auth.model.dto.response.payment.AdminSubscriptionResponse;
import com.julnow.auth.model.dto.response.payment.SubscriptionStatsResponse;
import com.julnow.auth.model.subscription.SubscriptionFilter;

// The subscription and plan pages of the admin web
public interface AdminSubscriptionService {

    PageResponse<AdminSubscriptionResponse> findAll(SubscriptionFilter filter, int page, int size);

    SubscriptionStatsResponse stats();

    AdminSubscriptionDetailResponse find(Long id);

    AdminPlanListResponse findPlans();
}
