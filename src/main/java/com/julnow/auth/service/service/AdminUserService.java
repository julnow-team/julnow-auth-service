package com.julnow.auth.service.service;

import com.julnow.auth.model.dto.request.user.UserStatusRequest;
import com.julnow.auth.model.dto.response.PageResponse;
import com.julnow.auth.model.dto.response.user.AdminUserResponse;
import com.julnow.auth.model.dto.response.user.UserStatsResponse;
import com.julnow.auth.model.user.UserFilter;

// The Users page of the admin web. See docs/api-contract.md "Users (T37)"
public interface AdminUserService {

    int REASON_MAX = 500;

    // GET /api/admin/users
    PageResponse<AdminUserResponse> findAll(UserFilter filter, int page, int size);

    // GET /api/admin/users/stats
    UserStatsResponse stats();

    // PATCH /api/admin/users/{id}/status. Suspends or reactivates a tenant or owner
    AdminUserResponse changeStatus(Long adminId, Long id, UserStatusRequest request);
}
