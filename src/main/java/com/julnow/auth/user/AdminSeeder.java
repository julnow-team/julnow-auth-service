package com.julnow.auth.user;

import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

// Creates the first SUPER_ADMIN on an empty database, so someone can log in to the admin web
@Component
public class AdminSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminSeeder.class);
    private static final String FULL_NAME = "Super Admin";
    private static final Pattern USERNAME_FORMAT = Pattern.compile("^[A-Za-z0-9._-]{3,50}$");

    private final UserRepository userRepository;
    private final AdminRoleRepository adminRoleRepository;
    private final PasswordEncoder passwordEncoder;
    private final String username;
    private final String email;
    private final String password;

    public AdminSeeder(UserRepository userRepository,
                       AdminRoleRepository adminRoleRepository,
                       PasswordEncoder passwordEncoder,
                       @Value("${julnow.admin.username:}") String username,
                       @Value("${julnow.admin.email:}") String email,
                       @Value("${julnow.admin.password:}") String password) {
        this.userRepository = userRepository;
        this.adminRoleRepository = adminRoleRepository;
        this.passwordEncoder = passwordEncoder;
        this.username = username.trim();
        this.email = email.trim();
        this.password = password;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (userRepository.existsByRole(Role.ADMIN)) {
            return;
        }
        if (!StringUtils.hasText(username) || !StringUtils.hasText(email) || !StringUtils.hasText(password)) {
            log.warn("No admin account yet. Set ADMIN_USERNAME, ADMIN_EMAIL and ADMIN_PASSWORD to create one.");
            return;
        }
        // Same rule as the DB CHECK, but with a clear message instead of a SQL error
        if (!USERNAME_FORMAT.matcher(username).matches()) {
            throw new IllegalStateException(
                    "ADMIN_USERNAME must be 3-50 letters, digits, dots, dashes or underscores");
        }

        AdminRole superAdmin = adminRoleRepository.getReferenceById(AdminRole.SUPER_ADMIN);
        User admin = User.newAdmin(FULL_NAME, username, email, passwordEncoder.encode(password), superAdmin);
        userRepository.save(admin);
        log.info("Created the first admin account '{}'", username);
    }
}
