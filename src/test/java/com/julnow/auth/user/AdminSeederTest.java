package com.julnow.auth.user;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

class AdminSeederTest {

    private UserRepository userRepository;
    private AdminRoleRepository adminRoleRepository;
    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
    private final AdminRole superAdmin = mock(AdminRole.class);

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        adminRoleRepository = mock(AdminRoleRepository.class);
        when(adminRoleRepository.getReferenceById(AdminRole.SUPER_ADMIN)).thenReturn(superAdmin);
    }

    private AdminSeeder seeder(String username, String email, String password) {
        return new AdminSeeder(userRepository, adminRoleRepository, passwordEncoder, username, email, password);
    }

    @Test
    void createsSuperAdminWhenNoAdminExists() {
        when(userRepository.existsByRole(Role.ADMIN)).thenReturn(false);

        seeder(" admin ", " admin@julnow.com ", "Admin@123").run(null);

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(saved.capture());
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
        when(userRepository.existsByRole(Role.ADMIN)).thenReturn(false);

        assertThrows(IllegalStateException.class,
                () -> seeder("ad min", "admin@julnow.com", "Admin@123").run(null));
        verify(userRepository, never()).save(any());
    }

    @Test
    void skipsWhenAnAdminExists() {
        when(userRepository.existsByRole(Role.ADMIN)).thenReturn(true);

        seeder("admin", "admin@julnow.com", "Admin@123").run(null);

        verify(userRepository, never()).save(any());
    }

    @Test
    void skipsWhenSettingsAreMissing() {
        when(userRepository.existsByRole(Role.ADMIN)).thenReturn(false);

        seeder("admin", "", "Admin@123").run(null);

        verify(userRepository, never()).save(any());
    }
}
