package com.julnow.auth.service.serviceImpl;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.julnow.auth.common.ApiException;
import com.julnow.auth.common.SearchText;
import com.julnow.auth.mapper.audit.AuditLogMapper;
import com.julnow.auth.mapper.auth.RefreshTokenMapper;
import com.julnow.auth.mapper.user.AdminUserMapper;
import com.julnow.auth.mapper.user.UserMapper;
import com.julnow.auth.model.audit.AuditAction;
import com.julnow.auth.model.audit.AuditTargetType;
import com.julnow.auth.model.dto.request.user.UserStatusRequest;
import com.julnow.auth.model.dto.response.PageResponse;
import com.julnow.auth.model.dto.response.user.AdminUserResponse;
import com.julnow.auth.model.dto.response.user.LateStatResponse;
import com.julnow.auth.model.dto.response.user.PaidStatResponse;
import com.julnow.auth.model.dto.response.user.StatResponse;
import com.julnow.auth.model.dto.response.user.UserStatsResponse;
import com.julnow.auth.model.subscription.Subscription;
import com.julnow.auth.model.user.User;
import com.julnow.auth.model.user.UserFilter;
import com.julnow.auth.model.user.UserStats;
import com.julnow.auth.model.user.UserStatus;
import com.julnow.auth.service.service.AdminAuthService;
import com.julnow.auth.service.service.AdminUserService;

@Service
public class AdminUserServiceImpl implements AdminUserService {

    private final AdminUserMapper adminUserMapper;
    private final UserMapper userMapper;
    private final RefreshTokenMapper refreshTokenMapper;
    private final AuditLogMapper auditLogMapper;
    private final AdminAuthService adminAuthService;
    private final Clock clock;

    public AdminUserServiceImpl(AdminUserMapper adminUserMapper, UserMapper userMapper,
                                RefreshTokenMapper refreshTokenMapper, AuditLogMapper auditLogMapper,
                                AdminAuthService adminAuthService, Clock clock) {
        this.adminUserMapper = adminUserMapper;
        this.userMapper = userMapper;
        this.refreshTokenMapper = refreshTokenMapper;
        this.auditLogMapper = auditLogMapper;
        this.adminAuthService = adminAuthService;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<AdminUserResponse> findAll(UserFilter filter, int page, int size) {
        if (filter.getStatus() == UserStatus.DELETED) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", "status: must be ACTIVE or SUSPENDED");
        }
        List<AdminUserResponse> items = adminUserMapper.findAll(filter, size, (long) page * size).stream()
                .map(AdminUserResponse::from)
                .toList();
        return PageResponse.of(items, page, size, adminUserMapper.countAll(filter));
    }

    @Override
    @Transactional(readOnly = true)
    public UserStatsResponse stats() {
        Instant now = clock.instant();
        UserStats stats = adminUserMapper.countStats(now.minus(30, ChronoUnit.DAYS));
        return new UserStatsResponse(now,
                StatResponse.of(stats.getTotal(), stats.getTotalBefore()),
                StatResponse.of(stats.getTenants(), stats.getTenantsBefore()),
                StatResponse.of(stats.getOwners(), stats.getOwnersBefore()),
                new PaidStatResponse(stats.getPaid(), null, stats.getOnTrial()),
                new LateStatResponse(stats.getLate(), Subscription.GRACE_DAYS),
                stats.getSuspended());
    }

    @Override
    @Transactional
    public AdminUserResponse changeStatus(Long adminId, Long id, UserStatusRequest request) {
        // The token can be older than a change of this admin
        adminAuthService.currentAdmin(adminId);
        UserStatus status = parseStatus(request.status());
        String reason = checkReason(status, request.reason());

        // A second admin waits here and then reads the new status
        User user = userMapper.findByIdForUpdate(id)
                .filter(found -> found.getStatus() != UserStatus.DELETED)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "User not found"));
        if (user.isAdmin()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "The status of an admin can't be changed here");
        }
        if (user.getStatus() != status) {
            saveStatus(adminId, id, status, reason);
        }
        return AdminUserResponse.from(adminUserMapper.findById(id).orElseThrow());
    }

    private void saveStatus(Long adminId, Long id, UserStatus status, String reason) {
        boolean suspend = status == UserStatus.SUSPENDED;
        userMapper.updateStatus(id, status);
        if (suspend) {
            refreshTokenMapper.revokeAll(id, clock.instant());
        }
        auditLogMapper.insert(adminId, suspend ? AuditAction.SUSPEND_USER : AuditAction.REACTIVATE_USER,
                AuditTargetType.USER, id, reason);
    }

    private static UserStatus parseStatus(String value) {
        if (UserStatus.ACTIVE.name().equals(value)) {
            return UserStatus.ACTIVE;
        }
        if (UserStatus.SUSPENDED.name().equals(value)) {
            return UserStatus.SUSPENDED;
        }
        throw new ApiException(HttpStatus.BAD_REQUEST, "STATUS_INVALID", "Status must be ACTIVE or SUSPENDED");
    }

    // Returns the reason to save. It can be null for ACTIVE
    private static String checkReason(UserStatus status, String value) {
        String reason = SearchText.clean(value);
        if (status == UserStatus.SUSPENDED && reason == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "REASON_REQUIRED", "Reason is required");
        }
        if (reason != null && reason.length() > REASON_MAX) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED",
                    "reason: can have at most " + REASON_MAX + " characters");
        }
        return reason;
    }
}
