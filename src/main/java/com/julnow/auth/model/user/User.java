package com.julnow.auth.model.user;

import java.time.Instant;

public class User {

    private Long id;

    private String fullName;

    private String email;

    private String phone;

    private String passwordHash;

    private Role role = Role.TENANT;

    private UserStatus status = UserStatus.ACTIVE;

    private boolean emailVerified;

    private boolean phoneVerified;

    private String avatarUrl;

    private String location;

    private String bio;

    // Only admins have a username and an admin role (DB CHECK)
    private String username;

    private AdminRole adminRole;

    // Null = the account never expires
    private Instant accountExpiresAt;

    private Instant lastLoginAt;

    private Instant createdAt;

    private Instant updatedAt;

    protected User() {
    }

    public static User newAdmin(String fullName, String username, String email, String passwordHash,
                                AdminRole adminRole) {
        User user = new User();
        user.fullName = fullName;
        user.username = username;
        user.email = email;
        user.passwordHash = passwordHash;
        user.role = Role.ADMIN;
        user.adminRole = adminRole;
        user.emailVerified = true;
        return user;
    }

    // Role TENANT and status ACTIVE are the defaults. The email is verified later with a code
    public static User newTenant(String fullName, String email, String phone, String passwordHash) {
        User user = new User();
        user.fullName = fullName;
        user.email = email;
        user.phone = phone;
        user.passwordHash = passwordHash;
        return user;
    }

    public boolean isAdmin() {
        return role == Role.ADMIN;
    }

    // Nobody proved that this account is theirs, so a new register can take it over
    public boolean isUnverifiedTenant() {
        return role == Role.TENANT && status == UserStatus.ACTIVE && !emailVerified && !phoneVerified;
    }

    public boolean isExpired(Instant now) {
        return accountExpiresAt != null && !accountExpiresAt.isAfter(now);
    }

    public Long getId() {
        return id;
    }

    public String getFullName() {
        return fullName;
    }

    public String getEmail() {
        return email;
    }

    public String getPhone() {
        return phone;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public Role getRole() {
        return role;
    }

    public UserStatus getStatus() {
        return status;
    }

    public boolean isEmailVerified() {
        return emailVerified;
    }

    public boolean isPhoneVerified() {
        return phoneVerified;
    }

    public String getAvatarUrl() {
        return avatarUrl;
    }

    public String getLocation() {
        return location;
    }

    public String getBio() {
        return bio;
    }

    public String getUsername() {
        return username;
    }

    public AdminRole getAdminRole() {
        return adminRole;
    }

    public Instant getAccountExpiresAt() {
        return accountExpiresAt;
    }

    public Instant getLastLoginAt() {
        return lastLoginAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
