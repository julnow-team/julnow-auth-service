package com.julnow.auth.config;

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

import com.julnow.auth.mapper.user.AdminRoleMapper;
import com.julnow.auth.mapper.user.UserMapper;
import com.julnow.auth.model.user.AdminRole;
import com.julnow.auth.model.user.Role;
import com.julnow.auth.model.user.User;

// Creates the first SUPER_ADMIN on an empty database, so someone can log in to the admin web
@Component
public class AdminSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminSeeder.class);
    private static final String FULL_NAME = "Super Admin";
    private static final Pattern USERNAME_FORMAT = Pattern.compile("^[A-Za-z0-9._-]{3,50}$");

    private final UserMapper userMapper;
    private final AdminRoleMapper adminRoleMapper;
    private final PasswordEncoder passwordEncoder;
    private final String username;
    private final String email;
    private final String password;

    public AdminSeeder(UserMapper userMapper,
                       AdminRoleMapper adminRoleMapper,
                       PasswordEncoder passwordEncoder,
                       @Value("${julnow.admin.username:}") String username,
                       @Value("${julnow.admin.email:}") String email,
                       @Value("${julnow.admin.password:}") String password) {
        this.userMapper = userMapper;
        this.adminRoleMapper = adminRoleMapper;
        this.passwordEncoder = passwordEncoder;
        this.username = username.trim();
        this.email = email.trim();
        this.password = password;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (userMapper.existsByRole(Role.ADMIN)) {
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

        // Flyway V2 always creates this role
        AdminRole superAdmin = adminRoleMapper.findByCode(AdminRole.SUPER_ADMIN)
                .orElseThrow(() -> new IllegalStateException("Role SUPER_ADMIN is missing"));
        User admin = User.newAdmin(FULL_NAME, username, email, passwordEncoder.encode(password), superAdmin);
        userMapper.insert(admin);
        log.info("Created the first admin account '{}'", username);
    }
}
