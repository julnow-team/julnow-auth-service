package com.julnow.auth.service.serviceImpl;

import java.nio.charset.StandardCharsets;
import java.time.Clock;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.julnow.auth.common.ApiException;
import com.julnow.auth.common.PhoneNumbers;
import com.julnow.auth.mapper.user.UserMapper;
import com.julnow.auth.model.dto.request.auth.otp.OtpVerifyRequest;
import com.julnow.auth.model.dto.request.auth.register.RegisterRequest;
import com.julnow.auth.model.dto.response.auth.otp.OtpResendResponse;
import com.julnow.auth.model.dto.response.auth.register.RegisterResponse;
import com.julnow.auth.model.dto.response.auth.token.TokenResponse;
import com.julnow.auth.model.dto.response.auth.user.UserResponse;
import com.julnow.auth.model.user.User;
import com.julnow.auth.security.JwtService;
import com.julnow.auth.service.service.OtpService;
import com.julnow.auth.service.service.UserAuthService;

@Service
public class UserAuthServiceImpl implements UserAuthService {

    private final UserMapper userMapper;
    private final OtpService otpService;
    private final JwtService jwtService;
    private final PasswordEncoder passwordEncoder;
    private final TransactionTemplate transaction;
    private final Clock clock;

    public UserAuthServiceImpl(UserMapper userMapper, OtpService otpService, JwtService jwtService,
                               PasswordEncoder passwordEncoder, TransactionTemplate transaction, Clock clock) {
        this.userMapper = userMapper;
        this.otpService = otpService;
        this.jwtService = jwtService;
        this.passwordEncoder = passwordEncoder;
        this.transaction = transaction;
        this.clock = clock;
    }

    // The transaction is only around the user and the code. The check after a duplicate needs to be outside
    @Override
    public RegisterResponse register(RegisterRequest request) {
        // @Size counts characters, BCrypt counts bytes
        if (request.password().getBytes(StandardCharsets.UTF_8).length > AdminAuthServiceImpl.MAX_PASSWORD_BYTES) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "password: is too long");
        }

        String email = request.email();
        String phone = request.phone() == null ? null : PhoneNumbers.normalize(request.phone());
        if (userMapper.existsByEmail(email)) {
            throw emailTaken();
        }
        if (phone != null && userMapper.existsByPhone(phone)) {
            throw duplicate(email);
        }

        User user = User.newTenant(request.fullName(), email, phone, passwordEncoder.encode(request.password()));
        try {
            transaction.executeWithoutResult(status -> {
                userMapper.insert(user);
                otpService.startVerification(user);
            });
        } catch (DuplicateKeyException e) {
            // Another request took it after the checks above
            throw duplicate(email);
        }
        return new RegisterResponse(UserResponse.from(user), OtpService.CODE_TTL.toSeconds(),
                OtpService.RESEND_AFTER.toSeconds());
    }

    // noRollbackFor: the used code and the wrong tries must be saved even when an error is sent
    @Override
    @Transactional(noRollbackFor = ApiException.class)
    public TokenResponse verifyOtp(OtpVerifyRequest request) {
        User user = otpService.verifyAccount(request.email(), request.code());
        AccountCheck.checkActive(user, clock.instant());

        userMapper.markEmailVerified(user.getId());
        userMapper.updateLastLogin(user.getId(), clock.instant());
        return new TokenResponse(jwtService.issueAccessToken(user.getId(), user.getRole()));
    }

    @Override
    public OtpResendResponse resendOtp(String email) {
        otpService.resendVerification(email);
        return new OtpResendResponse(OtpService.CODE_TTL.toSeconds(), OtpService.RESEND_AFTER.toSeconds());
    }

    // Looks at the email again, another request may have just taken both. The email goes first
    private ApiException duplicate(String email) {
        return userMapper.existsByEmail(email) ? emailTaken() : phoneTaken();
    }

    private static ApiException emailTaken() {
        return new ApiException(HttpStatus.CONFLICT, "EMAIL_TAKEN", "This email already has an account");
    }

    private static ApiException phoneTaken() {
        return new ApiException(HttpStatus.CONFLICT, "PHONE_TAKEN", "This phone number already has an account");
    }
}
