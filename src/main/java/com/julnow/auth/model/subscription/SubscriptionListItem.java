package com.julnow.auth.model.subscription;

import java.math.BigDecimal;
import java.time.Instant;

import com.julnow.auth.model.payment.CardBrand;
import com.julnow.auth.model.user.UserStatus;
import com.julnow.auth.model.user.UserTrust;

// A subscription with its owner and default card, for the admin pages
public class SubscriptionListItem {

    private Long id;

    private Long ownerId;

    private String ownerName;

    private String ownerEmail;

    private UserStatus ownerStatus;

    private String ownerPhone;

    private Instant memberSince;

    private UserTrust ownerTrust;

    private String planCode;

    private SubscriptionStatus status;

    // Null when there is no invoice
    private BillingStatus billing;

    // Price of the plan now
    private BigDecimal price;

    private Instant startedAt;

    private Instant endsAt;

    private Instant graceUntil;

    private boolean cancelAtPeriodEnd;

    // The card fields are null without a default card
    private CardBrand cardBrand;

    private String cardLast4;

    protected SubscriptionListItem() {
    }

    public Long getId() {
        return id;
    }

    public Long getOwnerId() {
        return ownerId;
    }

    public String getOwnerName() {
        return ownerName;
    }

    public String getOwnerEmail() {
        return ownerEmail;
    }

    public UserStatus getOwnerStatus() {
        return ownerStatus;
    }

    public String getOwnerPhone() {
        return ownerPhone;
    }

    public Instant getMemberSince() {
        return memberSince;
    }

    public UserTrust getOwnerTrust() {
        return ownerTrust;
    }

    public String getPlanCode() {
        return planCode;
    }

    public SubscriptionStatus getStatus() {
        return status;
    }

    public BillingStatus getBilling() {
        return billing;
    }

    public BigDecimal getPrice() {
        return price;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getEndsAt() {
        return endsAt;
    }

    public Instant getGraceUntil() {
        return graceUntil;
    }

    public boolean isCancelAtPeriodEnd() {
        return cancelAtPeriodEnd;
    }

    public CardBrand getCardBrand() {
        return cardBrand;
    }

    public String getCardLast4() {
        return cardLast4;
    }
}
