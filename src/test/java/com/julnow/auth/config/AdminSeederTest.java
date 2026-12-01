package com.julnow.auth.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.julnow.auth.mapper.user.AdminRoleMapper;
import com.julnow.auth.mapper.user.UserMapper;
import com.julnow.auth.model.user.AdminRole;
import com.julnow.auth.model.user.Role;
import com.julnow.auth.model.user.User;

class AdminSeederTest {

    private UserMapper userMapper;
    private AdminRoleMapper adminRoleMapper;
    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
    private final AdminRole superAdmin = mock(AdminRole.class);

    @BeforeEach
    void setUp() {
        userMapper = mock(UserMapper.class);
        adminRoleMapper = mock(AdminRoleMapper.class);
        when(adminRoleMapper.findByCode(AdminRole.SUPER_ADMIN)).thenReturn(Optional.of(superAdmin));
    }

    private AdminSeeder seeder(String username, String email, String password) {
        return new AdminSeeder(userMapper, adminRoleMapper, passwordEncoder, username, email, password);
    }

    @Test
    void createsSuperAdminWhenNoAdminExists() {
        when(userMapper.existsByRole(Role.ADMIN)).thenReturn(false);

        seeder(" admin ", " admin@julnow.com ", "Admin@123").run(null);

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userMapper).insert(saved.capture());
        User admin = saved.getValue();
        assertEquals("admin", admin.getUsername());
        assertEquals("admin@julnow.com", admin.getEmail());
        assertEquals(Role.ADMIN, admin.getRole());
        assertSame(superAdmin, admin.getAdminRole());
        assertTrue(admin.isEmailVerified());
        assertTrue(passwordEncoder.matches("Admin@123", admin.getPasswordHash()));
    }

    @Test
    void badUsernameStopsStartupWithAClearMessage() {
        when(userMapper.existsByRole(Role.ADMIN)).thenReturn(false);

        assertThrows(IllegalStateException.class,
                () -> seeder("ad min", "admin@julnow.com", "Admin@123").run(null));
        verify(userMapper, never()).insert(any());
    }

    @Test
    void skipsWhenAnAdminExists() {
        when(userMapper.existsByRole(Role.ADMIN)).thenReturn(true);

        seeder("admin", "admin@julnow.com", "Admin@123").run(null);

        verify(userMapper, never()).insert(any());
    }

    @Test
    void skipsWhenSettingsAreMissing() {
        when(userMapper.existsByRole(Role.ADMIN)).thenReturn(false);

        seeder("admin", "", "Admin@123").run(null);

        verify(userMapper, never()).insert(any());
    }
}
