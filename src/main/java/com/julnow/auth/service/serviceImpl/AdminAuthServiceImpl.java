package com.julnow.auth.service.serviceImpl;

import java.time.Clock;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.julnow.auth.common.ApiException;
import com.julnow.auth.mapper.user.UserMapper;
import com.julnow.auth.model.dto.request.auth.login.AdminLoginRequest;
import com.julnow.auth.model.dto.request.auth.mfa.MfaRequest;
import com.julnow.auth.model.dto.response.auth.admin.AdminResponse;
import com.julnow.auth.model.dto.response.auth.login.MfaChallengeResponse;
import com.julnow.auth.model.dto.response.auth.mfa.MfaResendResponse;
import com.julnow.auth.model.dto.response.auth.mfa.MfaResponse;
import com.julnow.auth.model.user.Permission;
import com.julnow.auth.model.user.User;
import com.julnow.auth.model.user.UserStatus;
import com.julnow.auth.security.JwtService;
import com.julnow.auth.service.service.AdminAuthService;
import com.julnow.auth.service.service.OtpService;

@Service
public class AdminAuthServiceImpl implements AdminAuthService {

    private final UserMapper userMapper;
    private final OtpService otpService;
    private final JwtService jwtService;
    private final PasswordCheck passwordCheck;
    private final Clock clock;

    public AdminAuthServiceImpl(UserMapper userMapper, OtpService otpService, JwtService jwtService,
                                PasswordCheck passwordCheck, Clock clock) {
        this.userMapper = userMapper;
        this.otpService = otpService;
        this.jwtService = jwtService;
        this.passwordCheck = passwordCheck;
        this.clock = clock;
    }

    @Override
    @Transactional
    public MfaChallengeResponse login(AdminLoginRequest request) {
        User user = passwordCheck.checkLogin(userMapper.findByLogin(request.login().trim()), request.password());
        if (!user.isAdmin()) {
            throw PasswordCheck.loginInvalid();
        }
        AccountCheck.checkActive(user, clock.instant());

        String mfaToken = otpService.startAdminMfa(user);
        return new MfaChallengeResponse(mfaToken, OtpService.CODE_TTL.toSeconds(),
                OtpService.RESEND_AFTER.toSeconds());
    }

    // noRollbackFor: the used code and the wrong tries must be saved even when an error is sent
    @Override
    @Transactional(noRollbackFor = ApiException.class)
    public MfaResponse verifyMfa(MfaRequest request) {
        User user = otpService.verifyAdminMfa(request.mfaToken(), request.code());

        // The account may have changed after the password step
        AccountCheck.checkActive(user, clock.instant());

        userMapper.updateLastLogin(user.getId(), clock.instant());
        String accessToken = jwtService.issueAdminAccessToken(user.getId(), user.getAdminRole().getCode(),
                user.getAdminRole().getPermissions());
        return new MfaResponse(accessToken, AdminResponse.from(user));
    }

    @Override
    public MfaResendResponse resendMfa(String mfaToken) {
        otpService.resendAdminMfa(mfaToken);
        return new MfaResendResponse(OtpService.CODE_TTL.toSeconds(), OtpService.RESEND_AFTER.toSeconds());
    }

    // GET /api/admin/me: loaded fresh, so a suspended or deleted admin is stopped even with a valid token.
    // Any problem is 401, then the web goes back to /login
    @Override
    @Transactional(readOnly = true)
    public AdminResponse currentAdmin(Long userId) {
        if (userId == null) {
            throw notLoggedIn();
        }
        User user = userMapper.findById(userId)
                .filter(User::isAdmin)
                .filter(found -> found.getStatus() == UserStatus.ACTIVE)
                .filter(found -> !found.isExpired(clock.instant()))
                .orElseThrow(AdminAuthServiceImpl::notLoggedIn);
        return AdminResponse.from(user);
    }

    @Override
    @Transactional(readOnly = true)
    public void checkPermission(Long userId, Permission permission) {
        if (!currentAdmin(userId).permissions().contains(permission.name())) {
            throw new AccessDeniedException(permission + " is needed");
        }
    }

    private static ApiException notLoggedIn() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Login is required");
    }
}
