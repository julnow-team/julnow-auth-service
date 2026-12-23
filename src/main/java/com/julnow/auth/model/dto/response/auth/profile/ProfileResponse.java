package com.julnow.auth.model.dto.response.auth.profile;

import java.time.Instant;

import com.julnow.auth.model.user.Role;
import com.julnow.auth.model.user.User;

// The Profile screen of the mobile app
public record ProfileResponse(
        Long id,
        String fullName,
        String email,
        String phone,
        Role role,
        boolean emailVerified,
        String avatarUrl,
        String location,
        String bio,
        Instant createdAt) {

    public static ProfileResponse from(User user) {
        return new ProfileResponse(user.getId(), user.getFullName(), user.getEmail(), user.getPhone(),
                user.getRole(), user.isEmailVerified(), user.getAvatarUrl(), user.getLocation(), user.getBio(),
                user.getCreatedAt());
    }
}
