package com.julnow.auth.model.user;

import java.time.Instant;
import java.util.EnumSet;
import java.util.Set;

public class AdminRole {

    public static final String SUPER_ADMIN = "SUPER_ADMIN";

    private String code;

    private String name;

    private String description;

    // System roles (SUPER_ADMIN) can't be edited or deleted
    private boolean system;

    private Instant createdAt;

    // Filled by the <collection> in AdminRoleMapper.xml, empty when the role has none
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
