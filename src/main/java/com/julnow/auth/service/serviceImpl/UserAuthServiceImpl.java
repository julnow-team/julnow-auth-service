package com.julnow.auth.service.serviceImpl;

import java.time.Clock;
import java.util.Optional;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.julnow.auth.common.ApiException;
import com.julnow.auth.common.Emails;
import com.julnow.auth.common.PhoneNumbers;
import com.julnow.auth.mapper.user.UserMapper;
import com.julnow.auth.model.dto.request.auth.login.UserLoginRequest;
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
    private final PasswordCheck passwordCheck;
    private final TransactionTemplate transaction;
    private final Clock clock;

    public UserAuthServiceImpl(UserMapper userMapper, OtpService otpService, JwtService jwtService,
                               PasswordEncoder passwordEncoder, PasswordCheck passwordCheck,
                               TransactionTemplate transaction, Clock clock) {
        this.userMapper = userMapper;
        this.otpService = otpService;
        this.jwtService = jwtService;
        this.passwordEncoder = passwordEncoder;
        this.passwordCheck = passwordCheck;
        this.transaction = transaction;
        this.clock = clock;
    }

    @Override
    public RegisterResponse register(RegisterRequest request) {
        // @Size counts characters, BCrypt counts bytes
        if (passwordCheck.isTooLong(request.password())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "password: is too long");
        }

        String phone = request.phone() == null ? null : PhoneNumbers.normalize(request.phone());
        User user = User.newTenant(request.fullName(), request.email(), phone,
                passwordEncoder.encode(request.password()));
        User saved;
        try {
            saved = transaction.execute(status -> save(user));
        } catch (DuplicateKeyException e) {
            // Another request took the email or phone at the same time. Now its row is there to check
            saved = transaction.execute(status -> save(user));
        }
        return new RegisterResponse(UserResponse.from(saved), OtpService.CODE_TTL.toSeconds(),
                OtpService.RESEND_AFTER.toSeconds());
    }

    // noRollbackFor: the used code and the wrong tries must be saved even when an error is sent
    @Override
    @Transactional(noRollbackFor = ApiException.class)
    public TokenResponse verifyOtp(OtpVerifyRequest request) {
        User user = otpService.verifyAccount(request.email(), request.code());
        AccountCheck.checkActive(user, clock.instant());
        // Someone else registered this email again after the user did. Their password must never be verified
        if (!passwordCheck.matches(request.password(), user.getPasswordHash())) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "PASSWORD_CHANGED",
                    "This is not the password of the last register, register again");
        }

        userMapper.markEmailVerified(user.getId());
        userMapper.updateLastLogin(user.getId(), clock.instant());
        return new TokenResponse(jwtService.issueAccessToken(user.getId(), user.getRole()));
    }

    @Override
    public OtpResendResponse resendOtp(String email) {
        otpService.resendVerification(email);
        return new OtpResendResponse(OtpService.CODE_TTL.toSeconds(), OtpService.RESEND_AFTER.toSeconds());
    }

    // An admin gets the same error as a wrong password, so nobody can skip the MFA here
    @Override
    @Transactional
    public TokenResponse login(UserLoginRequest request) {
        User user = passwordCheck.checkLogin(findByEmailOrPhone(request.login().trim()), request.password());
        if (user.isAdmin()) {
            throw PasswordCheck.loginInvalid();
        }
        AccountCheck.checkActive(user, clock.instant());
        AccountCheck.checkEmailVerified(user);

        userMapper.updateLastLogin(user.getId(), clock.instant());
        return new TokenResponse(jwtService.issueAccessToken(user.getId(), user.getRole()));
    }

    // With "@" it is an email. A text that is not a phone number finds nobody
    private Optional<User> findByEmailOrPhone(String login) {
        if (login.contains("@")) {
            return userMapper.findByEmail(Emails.normalize(login));
        }
        return login.matches(PhoneNumbers.PATTERN)
                ? userMapper.findByPhone(PhoneNumbers.normalize(login))
                : Optional.empty();
    }

    // Adds the user, or replaces the account with this email when nobody verified it
    private User save(User user) {
        User sameEmail = userMapper.findByEmail(user.getEmail()).orElse(null);
        User samePhone = user.getPhone() == null ? null : userMapper.findByPhone(user.getPhone()).orElse(null);
        // Always the lower id first, so two requests can't wait for each other
        if (sameEmail != null && samePhone != null && samePhone.getId() < sameEmail.getId()) {
            samePhone = lock(samePhone);
            sameEmail = lock(sameEmail);
        } else {
            sameEmail = lock(sameEmail);
            samePhone = lock(samePhone);
        }

        if (sameEmail != null) {
            if (!sameEmail.isUnverifiedTenant()) {
                throw emailTaken();
            }
            otpService.checkResendWait(sameEmail);
        }
        freePhone(user.getPhone(), samePhone, sameEmail);

        if (sameEmail == null) {
            userMapper.insert(user);
            otpService.startVerification(user);
            return user;
        }
        userMapper.replaceUnverified(sameEmail.getId(), user.getFullName(), user.getPhone(), user.getPasswordHash());
        otpService.startVerification(sameEmail);
        return userMapper.findById(sameEmail.getId()).orElseThrow();
    }

    private User lock(User user) {
        return user == null ? null : userMapper.findByIdForUpdate(user.getId()).orElse(null);
    }

    // A sign up that nobody finished must not keep a phone forever
    private void freePhone(String phone, User holder, User sameEmail) {
        // The holder may have lost the phone while we waited for the lock
        if (holder == null || !phone.equals(holder.getPhone())) {
            return;
        }
        if (sameEmail != null && holder.getId().equals(sameEmail.getId())) {
            return;
        }
        if (!holder.isUnverifiedTenant() || otpService.hasOpenCode(holder)) {
            throw phoneTaken();
        }
        userMapper.clearPhone(holder.getId());
    }

    private static ApiException emailTaken() {
        return new ApiException(HttpStatus.CONFLICT, "EMAIL_TAKEN", "This email already has an account");
    }

    private static ApiException phoneTaken() {
        return new ApiException(HttpStatus.CONFLICT, "PHONE_TAKEN", "This phone number already has an account");
    }
}
