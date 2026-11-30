package com.julnow.auth.auth.dto;

import java.util.List;

import com.julnow.auth.user.AdminRole;
import com.julnow.auth.user.Permission;
import com.julnow.auth.user.User;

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
