package com.julnow.auth.user;

import java.time.Instant;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "users")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String fullName;

    @Column(nullable = false)
    private String email;

    private String phone;

    @Column(nullable = false)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Role role = Role.TENANT;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private UserStatus status = UserStatus.ACTIVE;

    @Column(nullable = false)
    private boolean emailVerified;

    @Column(nullable = false)
    private boolean phoneVerified;

    private String avatarUrl;

    private String location;

    private String bio;

    // Only admins have a username and an admin role (DB CHECK)
    private String username;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "admin_role_code")
    private AdminRole adminRole;

    // Null = the account never expires
    private Instant accountExpiresAt;

    private Instant lastLoginAt;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(nullable = false)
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

    public boolean isAdmin() {
        return role == Role.ADMIN;
    }

    public boolean isExpired(Instant now) {
        return accountExpiresAt != null && !accountExpiresAt.isAfter(now);
    }

    public void markLoggedIn(Instant now) {
        lastLoginAt = now;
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
