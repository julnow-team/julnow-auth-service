package com.julnow.auth.user;

import java.time.Instant;
import java.util.EnumSet;
import java.util.Set;

import org.hibernate.annotations.CreationTimestamp;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;

@Entity
@Table(name = "admin_roles")
public class AdminRole {

    public static final String SUPER_ADMIN = "SUPER_ADMIN";

    @Id
    private String code;

    @Column(nullable = false)
    private String name;

    private String description;

    // System roles (SUPER_ADMIN) can't be edited or deleted
    @Column(name = "is_system", nullable = false)
    private boolean system;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    // A role has at most 10 permissions, and login always needs them
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "admin_role_permissions", joinColumns = @JoinColumn(name = "role_code"))
    @Column(name = "permission", nullable = false)
    @Enumerated(EnumType.STRING)
    private Set<Permission> permissions = EnumSet.noneOf(Permission.class);

    protected AdminRole() {
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public boolean isSystem() {
        return system;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Set<Permission> getPermissions() {
        return permissions;
    }
}
