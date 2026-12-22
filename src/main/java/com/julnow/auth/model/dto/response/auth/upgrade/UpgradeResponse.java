package com.julnow.auth.model.dto.response.auth.upgrade;

import com.julnow.auth.model.dto.response.auth.user.UserResponse;

// The app replaces its token with this one, the old token still says TENANT
public record UpgradeResponse(String accessToken, UserResponse user, SubscriptionResponse subscription) {
}
