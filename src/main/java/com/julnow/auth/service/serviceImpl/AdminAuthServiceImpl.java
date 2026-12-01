package com.julnow.auth.service.serviceImpl;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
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
import com.julnow.auth.model.user.User;
import com.julnow.auth.model.user.UserStatus;
import com.julnow.auth.security.JwtService;
import com.julnow.auth.service.service.AdminAuthService;
import com.julnow.auth.service.service.OtpService;

@Service
public class AdminAuthServiceImpl implements AdminAuthService {

    // BCrypt only reads the first 72 bytes, a longer password is never right
    private static final int MAX_PASSWORD_BYTES = 72;

    private final UserMapper userMapper;
    private final OtpService otpService;
    private final JwtService jwtService;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;
    // Compared when the login is not found, so the answer takes the same time
    private final String dummyHash;

    public AdminAuthServiceImpl(UserMapper userMapper, OtpService otpService, JwtService jwtService,
                                PasswordEncoder passwordEncoder, Clock clock) {
        this.userMapper = userMapper;
        this.otpService = otpService;
        this.jwtService = jwtService;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
        this.dummyHash = passwordEncoder.encode("dummy-password-for-unknown-login");
    }

    @Override
    @Transactional
    public MfaChallengeResponse login(AdminLoginRequest request) {
        Optional<User> found = userMapper.findByLogin(request.login().trim());
        String hash = found.map(User::getPasswordHash).orElse(dummyHash);
        boolean passwordOk = passwordMatches(request.password(), hash);

        if (found.isEmpty() || !passwordOk) {
            throw loginInvalid();
        }
        User user = found.get();
        if (!user.isAdmin() || user.getStatus() == UserStatus.DELETED) {
            throw loginInvalid();
        }
        AdminAccountCheck.checkActive(user, clock.instant());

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
        AdminAccountCheck.checkActive(user, clock.instant());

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

    private boolean passwordMatches(String password, String hash) {
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            passwordEncoder.matches("", hash);
            return false;
        }
        return passwordEncoder.matches(password, hash);
    }

    private static ApiException loginInvalid() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "LOGIN_INVALID", "Wrong login or password");
    }

    private static ApiException notLoggedIn() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Login is required");
    }
}
