package com.julnow.auth.model.dto.response.payment;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import com.julnow.auth.model.audit.AuditAction;
import com.julnow.auth.model.payment.PaymentFailure;
import com.julnow.auth.model.subscription.BillingStatus;
import com.julnow.auth.model.subscription.SubscriptionListItem;
import com.julnow.auth.model.subscription.SubscriptionStatus;
import com.julnow.auth.model.user.UserStatus;
import com.julnow.auth.model.user.UserTrust;

// The list item with more about the owner, the late days, the allowed actions and the history
public record AdminSubscriptionDetailResponse(
        Long id,
        Owner owner,
        String planCode,
        SubscriptionStatus status,
        BillingStatus billing,
        BigDecimal price,
        Instant startedAt,
        Instant endsAt,
        Instant graceUntil,
        boolean cancelAtPeriodEnd,
        CardResponse defaultCard,
        String nextPlanCode,
        Late late,
        InvoiceResponse openInvoice,
        Long lastPaymentId,
        List<AuditAction> allowedActions,
        List<SubscriptionEventResponse> events) {

    public record Owner(Long id, String fullName, String email, UserStatus status, String phone,
                        Instant memberSince, UserTrust trust) {
    }

    // Only a late plan (PAST_DUE) has it
    public record Late(int daysCharged, PaymentFailure lastFailureCode, int extendedDays) {
    }

    public static AdminSubscriptionDetailResponse from(SubscriptionListItem item, Late late,
                                                       InvoiceResponse openInvoice, Long lastPaymentId,
                                                       List<AuditAction> allowedActions,
                                                       List<SubscriptionEventResponse> events) {
        Owner owner = new Owner(item.getOwnerId(), item.getOwnerName(), item.getOwnerEmail(), item.getOwnerStatus(),
                item.getOwnerPhone(), item.getMemberSince(), item.getOwnerTrust());
        // nextPlanCode stays null until an admin can change the plan
        return new AdminSubscriptionDetailResponse(item.getId(), owner, item.getPlanCode(), item.getStatus(),
                item.getBilling(), item.getPrice(), item.getStartedAt(), item.getEndsAt(), item.getGraceUntil(),
                item.isCancelAtPeriodEnd(), AdminSubscriptionResponse.card(item), null, late, openInvoice,
                lastPaymentId, allowedActions, events);
    }
}
