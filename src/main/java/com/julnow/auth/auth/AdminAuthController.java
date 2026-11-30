package com.julnow.auth.auth;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.julnow.auth.auth.dto.AdminLoginRequest;
import com.julnow.auth.auth.dto.MfaChallengeResponse;
import com.julnow.auth.auth.dto.MfaRequest;
import com.julnow.auth.auth.dto.MfaResendRequest;
import com.julnow.auth.auth.dto.MfaResendResponse;
import com.julnow.auth.auth.dto.MfaResponse;

import jakarta.validation.Valid;

// Admin web login: password first, then a 6 digit code from the email
@RestController
@RequestMapping("/api/admin/auth")
public class AdminAuthController {

    private final AdminAuthService adminAuthService;

    public AdminAuthController(AdminAuthService adminAuthService) {
        this.adminAuthService = adminAuthService;
    }

    @PostMapping("/login")
    public MfaChallengeResponse login(@Valid @RequestBody AdminLoginRequest request) {
        return adminAuthService.login(request);
    }

    @PostMapping("/mfa")
    public MfaResponse mfa(@Valid @RequestBody MfaRequest request) {
        return adminAuthService.verifyMfa(request);
    }

    @PostMapping("/mfa/resend")
    public MfaResendResponse resend(@Valid @RequestBody MfaResendRequest request) {
        return adminAuthService.resendMfa(request.mfaToken());
    }
}
