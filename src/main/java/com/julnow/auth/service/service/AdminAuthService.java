package com.julnow.auth.service.service;

import com.julnow.auth.model.dto.request.auth.login.AdminLoginRequest;
import com.julnow.auth.model.dto.request.auth.mfa.MfaRequest;
import com.julnow.auth.model.dto.response.auth.admin.AdminResponse;
import com.julnow.auth.model.dto.response.auth.login.MfaChallengeResponse;
import com.julnow.auth.model.dto.response.auth.mfa.MfaResendResponse;
import com.julnow.auth.model.dto.response.auth.mfa.MfaResponse;
import com.julnow.auth.model.user.Permission;

// Admin login: password, then the code by email. See docs/api-contract.md "Login and MFA"
public interface AdminAuthService {

    MfaChallengeResponse login(AdminLoginRequest request);

    MfaResponse verifyMfa(MfaRequest request);

    MfaResendResponse resendMfa(String mfaToken);

    // GET /api/admin/me
    AdminResponse currentAdmin(Long userId);

    // Active admin with this permission in the database, the token can be old. 401 or 403
    void checkPermission(Long userId, Permission permission);
}
