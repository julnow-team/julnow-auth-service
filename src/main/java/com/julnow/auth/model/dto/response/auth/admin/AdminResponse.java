package com.julnow.auth.model.dto.response.auth.admin;

import java.util.List;

import com.julnow.auth.model.user.AdminRole;
import com.julnow.auth.model.user.Permission;
import com.julnow.auth.model.user.User;

// Same shape for the MFA response and GET /api/admin/me
public record AdminResponse(
        String fullName,
        String username,
        String roleCode,
        String roleName,
        String avatarUrl,
        List<String> permissions) {

    public static AdminResponse from(User user) {
        AdminRole role = user.getAdminRole();
        List<String> permissions = role.getPermissions().stream()
                .sorted()
                .map(Permission::name)
                .toList();
        return new AdminResponse(user.getFullName(), user.getUsername(), role.getCode(), role.getName(),
                user.getAvatarUrl(), permissions);
    }
}
