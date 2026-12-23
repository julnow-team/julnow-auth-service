package com.julnow.auth.service.serviceImpl;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.julnow.auth.common.ApiException;
import com.julnow.auth.common.PhoneNumbers;
import com.julnow.auth.mapper.audit.AuditLogMapper;
import com.julnow.auth.mapper.auth.OtpCodeMapper;
import com.julnow.auth.mapper.auth.RefreshTokenMapper;
import com.julnow.auth.mapper.user.UserMapper;
import com.julnow.auth.model.audit.AuditAction;
import com.julnow.auth.model.audit.AuditTargetType;
import com.julnow.auth.model.dto.request.auth.profile.ProfileRequest;
import com.julnow.auth.model.dto.response.auth.profile.ProfileResponse;
import com.julnow.auth.model.user.Role;
import com.julnow.auth.model.user.User;
import com.julnow.auth.model.user.UserStatus;
import com.julnow.auth.service.service.ProfileService;

@Service
public class ProfileServiceImpl implements ProfileService {

    private final UserMapper userMapper;
    private final OtpCodeMapper otpCodeMapper;
    private final RefreshTokenMapper refreshTokenMapper;
    private final AuditLogMapper auditLogMapper;
    private final PhoneCheck phoneCheck;
    private final PasswordCheck passwordCheck;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    public ProfileServiceImpl(UserMapper userMapper, OtpCodeMapper otpCodeMapper,
                              RefreshTokenMapper refreshTokenMapper, AuditLogMapper auditLogMapper,
                              PhoneCheck phoneCheck, PasswordCheck passwordCheck,
                              PasswordEncoder passwordEncoder, Clock clock) {
        this.userMapper = userMapper;
        this.otpCodeMapper = otpCodeMapper;
        this.refreshTokenMapper = refreshTokenMapper;
        this.auditLogMapper = auditLogMapper;
        this.phoneCheck = phoneCheck;
        this.passwordCheck = passwordCheck;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public ProfileResponse find(Long userId) {
        return ProfileResponse.from(checkAccount(userMapper.findById(userId)));
    }

    @Override
    @Transactional
    public ProfileResponse update(Long userId, ProfileRequest request) {
        String phone = request.phone() == null ? null : PhoneNumbers.normalize(request.phone());
        User holder = phone == null ? null : userMapper.findByPhone(phone).orElse(null);
        // Always the lower id first, the same as in register
        if (holder != null && holder.getId() < userId) {
            holder = lock(holder);
            checkAccount(userMapper.findByIdForUpdate(userId));
        } else {
            checkAccount(userMapper.findByIdForUpdate(userId));
            holder = lock(holder);
        }
        phoneCheck.freePhone(phone, holder, userId);

        try {
            userMapper.updateProfile(userId, request.fullName(), phone, request.location(), request.bio());
        } catch (DuplicateKeyException e) {
            // Another request took the phone at the same time
            throw PhoneCheck.phoneTaken();
        }
        return ProfileResponse.from(userMapper.findById(userId).orElseThrow());
    }

    // The user row is locked, so a suspend or an upgrade to owner has to wait
    @Override
    @Transactional
    public void delete(Long userId, String password) {
        User user = checkAccount(userMapper.findByIdForUpdate(userId));
        if (!passwordCheck.matches(password, user.getPasswordHash())) {
            // Not 401, the app logs out on a 401
            throw new ApiException(HttpStatus.BAD_REQUEST, "PASSWORD_INVALID", "Wrong password");
        }
        if (user.getRole() == Role.OWNER) {
            throw new ApiException(HttpStatus.CONFLICT, "OWNER_DELETE_NOT_ALLOWED",
                    "An owner account can't be deleted here, contact JulNow");
        }

        // The random part is there so nobody can register this email first and block the delete
        String email = "deleted-" + userId + "-" + UUID.randomUUID() + "@deleted.invalid";
        userMapper.anonymize(userId, email, passwordEncoder.encode(UUID.randomUUID().toString()));
        // The codes have the old email in them
        otpCodeMapper.deleteByUserId(userId);
        refreshTokenMapper.revokeAll(userId, clock.instant());
        auditLogMapper.insert(userId, AuditAction.DELETE_ACCOUNT, AuditTargetType.USER, userId, null);
    }

    // The role and status come from the database, the token can be old
    private static User checkAccount(Optional<User> found) {
        User user = found
                .filter(row -> row.getStatus() != UserStatus.DELETED)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Login is required"));
        if (user.isAdmin()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Admins have no mobile profile");
        }
        AccountCheck.checkNotSuspended(user);
        return user;
    }

    private User lock(User user) {
        return user == null ? null : userMapper.findByIdForUpdate(user.getId()).orElse(null);
    }
}
