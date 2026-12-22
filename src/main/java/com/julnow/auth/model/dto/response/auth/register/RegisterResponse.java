package com.julnow.auth.model.dto.response.auth.register;

import com.fasterxml.jackson.annotation.JsonUnwrapped;

import com.julnow.auth.model.dto.response.auth.user.UserResponse;

// The user fields and the two times of the code, all on one level
public record RegisterResponse(@JsonUnwrapped UserResponse user, long expiresIn, long resendAfter) {
}
