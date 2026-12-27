package com.julnow.auth.model.dto.response.payment;

import java.math.BigDecimal;
import java.time.Instant;

import com.julnow.auth.model.subscription.BillingStatus;
import com.julnow.auth.model.subscription.SubscriptionListItem;
import com.julnow.auth.model.subscription.SubscriptionStatus;
import com.julnow.auth.model.user.UserStatus;

// One item of GET /api/admin/auth/subscriptions, see docs/api-contract.md "Subscriptions and billing"
public record AdminSubscriptionResponse(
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
        CardResponse defaultCard) {

    public record Owner(Long id, String fullName, String email, UserStatus status) {
    }

    public static AdminSubscriptionResponse from(SubscriptionListItem item) {
        return new AdminSubscriptionResponse(item.getId(),
                new Owner(item.getOwnerId(), item.getOwnerName(), item.getOwnerEmail(), item.getOwnerStatus()),
                item.getPlanCode(), item.getStatus(), item.getBilling(), item.getPrice(), item.getStartedAt(),
                item.getEndsAt(), item.getGraceUntil(), item.isCancelAtPeriodEnd(), card(item));
    }

    static CardResponse card(SubscriptionListItem item) {
        return item.getCardBrand() == null ? null : new CardResponse(item.getCardBrand(), item.getCardLast4());
    }
}
