package com.julnow.auth.service.service;

import com.julnow.auth.model.dto.request.auth.register.RegisterRequest;
import com.julnow.auth.model.dto.response.auth.user.UserResponse;

// Mobile sign up. See docs/api-contract.md "Mobile auth"
public interface UserAuthService {

    UserResponse register(RegisterRequest request);
}
