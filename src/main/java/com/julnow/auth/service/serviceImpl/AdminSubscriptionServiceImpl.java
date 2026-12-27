package com.julnow.auth.service.serviceImpl;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.julnow.auth.common.ApiException;
import com.julnow.auth.mapper.payment.InvoiceMapper;
import com.julnow.auth.mapper.payment.PaymentMapper;
import com.julnow.auth.mapper.subscription.AdminSubscriptionMapper;
import com.julnow.auth.mapper.subscription.PlanMapper;
import com.julnow.auth.mapper.subscription.SubscriptionMapper;
import com.julnow.auth.model.audit.AuditAction;
import com.julnow.auth.model.dto.response.PageResponse;
import com.julnow.auth.model.dto.response.payment.AdminPlanListResponse;
import com.julnow.auth.model.dto.response.payment.AdminPlanResponse;
import com.julnow.auth.model.dto.response.payment.AdminSubscriptionDetailResponse;
import com.julnow.auth.model.dto.response.payment.AdminSubscriptionResponse;
import com.julnow.auth.model.dto.response.payment.InvoiceResponse;
import com.julnow.auth.model.dto.response.payment.SubscriptionEventResponse;
import com.julnow.auth.model.dto.response.payment.SubscriptionStatsResponse;
import com.julnow.auth.model.payment.Invoice;
import com.julnow.auth.model.payment.Payment;
import com.julnow.auth.model.payment.PaymentFailure;
import com.julnow.auth.model.payment.PaymentStatus;
import com.julnow.auth.model.subscription.PlanCount;
import com.julnow.auth.model.subscription.PlanFilter;
import com.julnow.auth.model.subscription.Subscription;
import com.julnow.auth.model.subscription.SubscriptionEvent;
import com.julnow.auth.model.subscription.SubscriptionFilter;
import com.julnow.auth.model.subscription.SubscriptionListItem;
import com.julnow.auth.model.subscription.SubscriptionStats;
import com.julnow.auth.model.subscription.SubscriptionStatus;
import com.julnow.auth.model.user.UserStatus;
import com.julnow.auth.service.service.AdminSubscriptionService;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Service
public class AdminSubscriptionServiceImpl implements AdminSubscriptionService {

    private static final int EVENT_LIMIT = 50;

    private final AdminSubscriptionMapper adminSubscriptionMapper;
    private final SubscriptionMapper subscriptionMapper;
    private final InvoiceMapper invoiceMapper;
    private final PaymentMapper paymentMapper;
    private final PlanMapper planMapper;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public AdminSubscriptionServiceImpl(AdminSubscriptionMapper adminSubscriptionMapper,
                                        SubscriptionMapper subscriptionMapper, InvoiceMapper invoiceMapper,
                                        PaymentMapper paymentMapper, PlanMapper planMapper,
                                        ObjectMapper objectMapper, Clock clock) {
        this.adminSubscriptionMapper = adminSubscriptionMapper;
        this.subscriptionMapper = subscriptionMapper;
        this.invoiceMapper = invoiceMapper;
        this.paymentMapper = paymentMapper;
        this.planMapper = planMapper;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<AdminSubscriptionResponse> findAll(SubscriptionFilter filter, int page, int size) {
        if (filter.getStatus() == SubscriptionStatus.CANCELLED) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED",
                    "status: must be TRIALING, ACTIVE, PAST_DUE or EXPIRED");
        }
        if (filter.getPlan() == PlanFilter.NONE) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED",
                    "plan: must be TRIAL, STARTER or PRO");
        }
        List<AdminSubscriptionResponse> items = adminSubscriptionMapper.findAll(filter, size, (long) page * size)
                .stream()
                .map(AdminSubscriptionResponse::from)
                .toList();
        return PageResponse.of(items, page, size, adminSubscriptionMapper.countAll(filter));
    }

    @Override
    @Transactional(readOnly = true)
    public SubscriptionStatsResponse stats() {
        Instant now = clock.instant();
        SubscriptionStats stats = adminSubscriptionMapper.countStats(now, now.plus(7, ChronoUnit.DAYS));
        return new SubscriptionStatsResponse(now, stats.getAll(), stats.getHealthy(), stats.getNeedsAction(),
                stats.getActive(), stats.getOnTrial(),
                new SubscriptionStatsResponse.Late(stats.getLate(), stats.getAmountAtRisk()),
                stats.getRenewals(), adminSubscriptionMapper.sumPaidSince(now.minus(30, ChronoUnit.DAYS)));
    }

    @Override
    @Transactional(readOnly = true)
    public AdminSubscriptionDetailResponse find(Long id) {
        SubscriptionListItem item = adminSubscriptionMapper.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "SUBSCRIPTION_NOT_FOUND",
                        "Subscription not found"));
        Subscription subscription = subscriptionMapper.findByUserId(item.getOwnerId()).orElseThrow();
        Invoice open = invoiceMapper.findPending(id).orElse(null);
        boolean endedLate = invoiceMapper.findLastClosed(id).map(Invoice::isFailedLate).orElse(false);
        List<AuditAction> actions = subscription.allowedAdminActions(item.getOwnerStatus() == UserStatus.SUSPENDED,
                endedLate, clock.instant());
        List<SubscriptionEventResponse> events = adminSubscriptionMapper.findEvents(id, EVENT_LIMIT).stream()
                .map(this::toResponse)
                .toList();
        return AdminSubscriptionDetailResponse.from(item, late(subscription, open),
                open == null ? null : InvoiceResponse.from(open),
                paymentMapper.findLastIdBySubscriptionId(id).orElse(null), actions, events);
    }

    @Override
    @Transactional(readOnly = true)
    public AdminPlanListResponse findPlans() {
        Map<String, Long> subscribers = adminSubscriptionMapper.countSubscribers().stream()
                .collect(Collectors.toMap(PlanCount::getCode, PlanCount::getCount));
        return new AdminPlanListResponse(planMapper.findAll().stream()
                .map(plan -> AdminPlanResponse.from(plan, subscribers.getOrDefault(plan.getCode(), 0L)))
                .toList());
    }

    private AdminSubscriptionDetailResponse.Late late(Subscription subscription, Invoice open) {
        if (!subscription.isLate()) {
            return null;
        }
        if (open == null) {
            return new AdminSubscriptionDetailResponse.Late(0, null, 0);
        }
        PaymentFailure lastFailure = paymentMapper.findByInvoiceId(open.getId()).stream()
                .filter(payment -> payment.getStatus() == PaymentStatus.FAILED)
                .map(Payment::getFailureCode)
                .findFirst()
                .orElse(null);
        // No extra days until an admin can give more time
        return new AdminSubscriptionDetailResponse.Late(open.getAttemptCount(), lastFailure, 0);
    }

    private SubscriptionEventResponse toResponse(SubscriptionEvent event) {
        if (event.isAdminAction()) {
            return new SubscriptionEventResponse.Admin(event.getType(), event.getAt(), event.getAdminName(),
                    reason(event.getDetail()));
        }
        return new SubscriptionEventResponse.Billing(event.getType(), event.getAt(), event.getAmount(),
                event.getFailureCode(), event.getInvoiceId());
    }

    // Only the reason leaves the detail. Old rows can have plain text there
    private String reason(String detail) {
        if (detail == null) {
            return null;
        }
        try {
            JsonNode reason = objectMapper.readTree(detail).path("reason");
            return reason.isString() ? reason.asString() : null;
        } catch (JacksonException e) {
            return null;
        }
    }
}
