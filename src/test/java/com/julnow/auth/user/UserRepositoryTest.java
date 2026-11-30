package com.julnow.auth.user;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumSet;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.test.context.ActiveProfiles;

// Runs against the local Postgres, every test is rolled back
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
class UserRepositoryTest {

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private AdminRoleRepository adminRoleRepository;

    @Autowired
    private TestEntityManager entityManager;

    @BeforeEach
    void setUp() {
        AdminRole moderator = adminRoleRepository.getReferenceById("MODERATOR");
        userRepository.save(User.newAdmin("Test Admin", "Repo.Admin", "Repo.Admin@Julnow.test", "hash", moderator));
        entityManager.flush();
        entityManager.clear();
    }

    @Test
    void usernameIgnoresCase() {
        for (String login : new String[] {"repo.admin", "Repo.Admin", "REPO.ADMIN"}) {
            User user = userRepository.findByLogin(login).orElseThrow();
            // Shown as it was created
            assertEquals("Repo.Admin", user.getUsername());
        }
    }

    @Test
    void emailIgnoresCase() {
        assertTrue(userRepository.findByLogin("repo.admin@julnow.test").isPresent());
        assertTrue(userRepository.findByLogin("REPO.ADMIN@JULNOW.TEST").isPresent());
    }

    @Test
    void unknownLoginIsEmpty() {
        assertTrue(userRepository.findByLogin("nobody").isEmpty());
        assertTrue(userRepository.findByLogin("nobody@julnow.test").isEmpty());
    }

    @Test
    void adminRoleComesWithItsPermissions() {
        User user = userRepository.findByLogin("repo.admin").orElseThrow();

        assertEquals("MODERATOR", user.getAdminRole().getCode());
        assertEquals(Set.of(Permission.OVERVIEW_VIEW, Permission.USERS_VIEW, Permission.LISTINGS_VIEW,
                Permission.LISTINGS_MODERATE, Permission.REPORTS_MANAGE), user.getAdminRole().getPermissions());
    }

    @Test
    void superAdminHasAllPermissions() {
        AdminRole superAdmin = adminRoleRepository.findById(AdminRole.SUPER_ADMIN).orElseThrow();

        assertTrue(superAdmin.isSystem());
        assertEquals(EnumSet.allOf(Permission.class), superAdmin.getPermissions());
    }
}
