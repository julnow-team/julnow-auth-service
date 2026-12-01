package com.julnow.auth.service.service;

import com.julnow.auth.model.dto.request.auth.login.AdminLoginRequest;
import com.julnow.auth.model.dto.request.auth.mfa.MfaRequest;
import com.julnow.auth.model.dto.response.auth.admin.AdminResponse;
import com.julnow.auth.model.dto.response.auth.login.MfaChallengeResponse;
import com.julnow.auth.model.dto.response.auth.mfa.MfaResendResponse;
import com.julnow.auth.model.dto.response.auth.mfa.MfaResponse;

// Admin login: password, then the code by email. See docs/api-contract.md "Login and MFA"
public interface AdminAuthService {

    MfaChallengeResponse login(AdminLoginRequest request);

    MfaResponse verifyMfa(MfaRequest request);

    MfaResendResponse resendMfa(String mfaToken);

    // GET /api/admin/me
    AdminResponse currentAdmin(Long userId);
}
