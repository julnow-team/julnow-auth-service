package com.julnow.auth.model.dto.response.auth.user;

import com.julnow.auth.model.user.Role;
import com.julnow.auth.model.user.User;

// A tenant or owner as the mobile app sees it
public record UserResponse(
        Long id,
        String fullName,
        String email,
        String phone,
        Role role,
        boolean emailVerified) {

    public static UserResponse from(User user) {
        return new UserResponse(user.getId(), user.getFullName(), user.getEmail(), user.getPhone(),
                user.getRole(), user.isEmailVerified());
    }
}
