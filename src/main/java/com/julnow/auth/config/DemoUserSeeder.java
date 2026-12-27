package com.julnow.auth.config;

import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.julnow.auth.mapper.user.AdminRoleMapper;
import com.julnow.auth.mapper.user.UserMapper;
import com.julnow.auth.model.dto.request.payment.PaymentMethodRequest;
import com.julnow.auth.model.subscription.Plan;
import com.julnow.auth.model.user.AdminRole;
import com.julnow.auth.model.user.Role;
import com.julnow.auth.model.user.User;
import com.julnow.auth.model.user.UserStatus;
import com.julnow.auth.service.service.InvoiceService;
import com.julnow.auth.service.service.OwnerUpgradeService;
import com.julnow.auth.service.service.PaymentMethodService;

// Adds demo owners, tenants and admins to the local database. Never runs on staging or prod
@Component
@Profile("dev & !staging & !prod")
public class DemoUserSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoUserSeeder.class);

    // The test card that always works
    private static final String TEST_CARD = "4242424242424242";

    // The test card without money
    private static final String EMPTY_CARD = "4000000000009995";

    // The demo listings in listing-service (db/dev) belong to these two ids
    private static final List<DemoOwner> OWNERS = List.of(
            new DemoOwner(1001, "Sok Dara (Demo)", "owner.dara@example.com"),
            new DemoOwner(1002, "Chan Vuthy (Demo)", "owner.vuthy@example.com"));

    // For the billing job. Their ids are below the other ones, so a new user never gets them
    private static final DemoOwner RENEWS = new DemoOwner(991, "Kim Neang (Demo)", "owner.neang@example.com");
    private static final DemoOwner BECOMES_LATE = new DemoOwner(992, "Meas Rithy (Demo)", "owner.rithy@example.com");
    private static final DemoOwner EXPIRES = new DemoOwner(993, "Chea Sokun (Demo)", "owner.sokun@example.com");

    private static final List<DemoTenant> TENANTS = List.of(
            new DemoTenant("សុភា (សាកល្បង)", "tenant.sophea@example.com"),
            new DemoTenant("Keo Bopha (Demo)", "tenant.bopha@example.com"),
            new DemoTenant("John Smith (Demo)", "tenant.john@example.com"),
            // One for each team member
            new DemoTenant("Duon Kimay (Demo)", "duon@example.com"),
            new DemoTenant("Ki Sreynith (Demo)", "ki@example.com"),
            new DemoTenant("Mean Seyha (Demo)", "mean@example.com"),
            new DemoTenant("Neak Pichvothanakpong (Demo)", "neak@example.com"),
            new DemoTenant("Pon Somnang (Demo)", "pon@example.com"),
            new DemoTenant("Thol Somengly (Demo)", "thol@example.com"),
            new DemoTenant("TUN Sopheak (Demo)", "tun@example.com"),
            new DemoTenant("Vy Sievyi (Demo)", "vy@example.com"));

    // One for each admin role, the Super Admin comes from AdminSeeder
    private static final List<DemoAdmin> ADMINS = List.of(
            new DemoAdmin("Finance Admin (Demo)", "admin.finance", "admin.finance@example.com", "FINANCE"),
            new DemoAdmin("Moderator Admin (Demo)", "admin.moderator", "admin.moderator@example.com", "MODERATOR"),
            new DemoAdmin("Support Admin (Demo)", "admin.support", "admin.support@example.com", "SUPPORT"));

    private final UserMapper userMapper;
    private final AdminRoleMapper adminRoleMapper;
    private final OwnerUpgradeService ownerUpgradeService;
    private final PaymentMethodService paymentMethodService;
    private final InvoiceService invoiceService;
    private final PasswordEncoder passwordEncoder;
    private final JdbcTemplate jdbcTemplate;
    private final String password;

    public DemoUserSeeder(UserMapper userMapper,
                          AdminRoleMapper adminRoleMapper,
                          OwnerUpgradeService ownerUpgradeService,
                          PaymentMethodService paymentMethodService,
                          InvoiceService invoiceService,
                          PasswordEncoder passwordEncoder,
                          JdbcTemplate jdbcTemplate,
                          @Value("${julnow.demo.password}") String password) {
        this.userMapper = userMapper;
        this.adminRoleMapper = adminRoleMapper;
        this.ownerUpgradeService = ownerUpgradeService;
        this.paymentMethodService = paymentMethodService;
        this.invoiceService = invoiceService;
        this.passwordEncoder = passwordEncoder;
        this.jdbcTemplate = jdbcTemplate;
        this.password = password;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        OWNERS.forEach(this::addOwner);
        payPro(OWNERS.getFirst());
        List.of(RENEWS, BECOMES_LATE, EXPIRES).forEach(this::addOwner);
        endPeriod(RENEWS, TEST_CARD);
        endPeriod(BECOMES_LATE, EMPTY_CARD);
        endGrace(EXPIRES);
        TENANTS.forEach(this::addTenant);
        addAdmins();
    }

    private void addOwner(DemoOwner owner) {
        Optional<User> sameEmail = userMapper.findByEmail(owner.email());
        if (sameEmail.isPresent()) {
            if (sameEmail.get().getId() != owner.id()) {
                log.warn("{} has id {}, not {}. The demo listings of owner {} have no real owner",
                        owner.email(), sameEmail.get().getId(), owner.id(), owner.id());
                return;
            }
            restartTrial(owner);
            return;
        }
        if (userMapper.findById(owner.id()).isPresent()) {
            log.warn("User id {} is already taken, so {} was not added. The demo listings of owner {} belong to "
                    + "another user", owner.id(), owner.email(), owner.id());
            return;
        }

        jdbcTemplate.update("""
                INSERT INTO users (id, full_name, email, password_hash, email_verified)
                OVERRIDING SYSTEM VALUE
                VALUES (?, ?, ?, ?, TRUE)""",
                owner.id(), owner.fullName(), owner.email(), passwordEncoder.encode(password));
        moveSequencePast(owner.id());
        // The same way a tenant becomes an owner in the app, so the trial is the same too
        ownerUpgradeService.upgrade(owner.id());
        log.info("Added the demo owner {}", owner.email());
    }

    // Dara has more listings than a trial allows, so Dara pays for PRO the same way as in the app
    private void payPro(DemoOwner owner) {
        boolean onTrial = isActiveDemoOwner(owner)
                && Boolean.TRUE.equals(jdbcTemplate.queryForObject("""
                        SELECT EXISTS (SELECT 1 FROM subscriptions
                                       WHERE user_id = ? AND plan_code = 'TRIAL' AND status = 'TRIALING')""",
                        Boolean.class, owner.id()));
        if (!onTrial) {
            return;
        }
        long invoiceId = invoiceService.checkout(owner.id(), Plan.PRO).id();
        invoiceService.pay(owner.id(), invoiceId, cardId(owner.id(), TEST_CARD));
        log.info("The demo owner {} is on PRO now", owner.email());
    }

    private boolean isActiveDemoOwner(DemoOwner owner) {
        return userMapper.findById(owner.id())
                .filter(user -> owner.email().equalsIgnoreCase(user.getEmail()))
                .filter(user -> user.getStatus() == UserStatus.ACTIVE)
                .isPresent();
    }

    private Long cardId(long ownerId, String number) {
        return paymentMethodService.findAll(ownerId).items().stream()
                .filter(card -> number.endsWith(card.last4()))
                .findFirst()
                .orElseGet(() -> paymentMethodService.add(ownerId, new PaymentMethodRequest(number, 12, 2099)))
                .id();
    }

    // A paid STARTER plan that ended an hour ago. Every start puts it back, so the demo can be shown again
    private void endPeriod(DemoOwner owner, String cardNumber) {
        if (!isActiveDemoOwner(owner)) {
            return;
        }
        paymentMethodService.setDefault(owner.id(), cardId(owner.id(), cardNumber));
        jdbcTemplate.update("""
                UPDATE invoices SET status = 'FAILED'
                WHERE status = 'PENDING' AND subscription_id = (SELECT id FROM subscriptions WHERE user_id = ?)""",
                owner.id());
        jdbcTemplate.update("""
                UPDATE subscriptions
                SET plan_code = 'STARTER', status = 'ACTIVE', started_at = NOW() - INTERVAL '31 days',
                    current_period_end = NOW() - INTERVAL '1 hour', grace_until = NULL, cancel_at_period_end = FALSE
                WHERE user_id = ?""", owner.id());
    }

    // The same, but all three charges failed and the late days ended an hour ago
    private void endGrace(DemoOwner owner) {
        if (!isActiveDemoOwner(owner)) {
            return;
        }
        endPeriod(owner, EMPTY_CARD);
        jdbcTemplate.update("""
                UPDATE subscriptions
                SET status = 'PAST_DUE', current_period_end = NOW() - INTERVAL '73 hours',
                    grace_until = NOW() - INTERVAL '1 hour'
                WHERE user_id = ?""", owner.id());
        jdbcTemplate.update("""
                INSERT INTO invoices (subscription_id, plan_code, amount, status, attempt_count, period_start,
                                      period_end)
                SELECT s.id, p.code, p.price_monthly, 'PENDING', 3, CURRENT_DATE - 3, CURRENT_DATE + 27
                FROM subscriptions s
                JOIN plans p ON p.code = s.plan_code
                WHERE s.user_id = ?""", owner.id());
    }

    // Every start gives a new full trial, so it never ends in the middle of a demo. Paid or ended plans stay
    private void restartTrial(DemoOwner owner) {
        int updated = jdbcTemplate.update("""
                UPDATE subscriptions s
                SET started_at = NOW(), current_period_end = NOW() + make_interval(days => p.trial_days)
                FROM plans p
                WHERE p.code = s.plan_code AND s.user_id = ? AND s.plan_code = 'TRIAL' AND s.status = 'TRIALING'""",
                owner.id());
        if (updated > 0) {
            log.info("Started the trial of the demo owner {} again", owner.email());
        }
    }

    private void addTenant(DemoTenant tenant) {
        if (userMapper.findByEmail(tenant.email()).isPresent()) {
            return;
        }
        User user = User.newTenant(tenant.fullName(), tenant.email(), null, passwordEncoder.encode(password));
        userMapper.insert(user);
        userMapper.markEmailVerified(user.getId());
        log.info("Added the demo tenant {}", tenant.email());
    }

    // AdminSeeder adds the Super Admin only when there is no admin, so never be the first one
    private void addAdmins() {
        if (userMapper.existsByRole(Role.ADMIN)) {
            ADMINS.forEach(this::addAdmin);
        } else {
            log.info("No admin account yet, the demo admins are added at a later start");
        }
    }

    private void addAdmin(DemoAdmin admin) {
        if (userMapper.findByEmail(admin.email()).isPresent()) {
            return;
        }
        if (userMapper.findByUsername(admin.username()).isPresent()) {
            log.warn("Username {} is already taken, so {} was not added", admin.username(), admin.email());
            return;
        }
        Optional<AdminRole> role = adminRoleMapper.findByCode(admin.roleCode());
        if (role.isEmpty()) {
            log.warn("Role {} is missing, so {} was not added", admin.roleCode(), admin.email());
            return;
        }
        userMapper.insert(User.newAdmin(admin.fullName(), admin.username(), admin.email(),
                passwordEncoder.encode(password), role.get()));
        log.info("Added the demo admin {}", admin.email());
    }

    // On a new database the normal ids would reach the fixed id one day. Never moves the sequence back
    private void moveSequencePast(long id) {
        jdbcTemplate.queryForList(
                "SELECT setval('users_id_seq', ?) FROM users_id_seq WHERE last_value < ?", id, id);
    }

    private record DemoOwner(long id, String fullName, String email) {
    }

    private record DemoTenant(String fullName, String email) {
    }

    private record DemoAdmin(String fullName, String username, String email, String roleCode) {
    }
}
