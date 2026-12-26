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

import com.julnow.auth.mapper.user.UserMapper;
import com.julnow.auth.model.dto.request.payment.PaymentMethodRequest;
import com.julnow.auth.model.subscription.Plan;
import com.julnow.auth.model.user.User;
import com.julnow.auth.model.user.UserStatus;
import com.julnow.auth.service.service.InvoiceService;
import com.julnow.auth.service.service.OwnerUpgradeService;
import com.julnow.auth.service.service.PaymentMethodService;

// Adds demo owners and tenants to the local database. Never runs on staging or prod
@Component
@Profile("dev & !staging & !prod")
public class DemoUserSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoUserSeeder.class);

    // The test card that always works
    private static final String TEST_CARD = "4242424242424242";

    // The demo listings in listing-service (db/dev) belong to these two ids
    private static final List<DemoOwner> OWNERS = List.of(
            new DemoOwner(1001, "Sok Dara (Demo)", "owner.dara@example.com"),
            new DemoOwner(1002, "Chan Vuthy (Demo)", "owner.vuthy@example.com"));

    private static final List<DemoTenant> TENANTS = List.of(
            new DemoTenant("សុភា (សាកល្បង)", "tenant.sophea@example.com"),
            new DemoTenant("Keo Bopha (Demo)", "tenant.bopha@example.com"),
            new DemoTenant("John Smith (Demo)", "tenant.john@example.com"));

    private final UserMapper userMapper;
    private final OwnerUpgradeService ownerUpgradeService;
    private final PaymentMethodService paymentMethodService;
    private final InvoiceService invoiceService;
    private final PasswordEncoder passwordEncoder;
    private final JdbcTemplate jdbcTemplate;
    private final String password;

    public DemoUserSeeder(UserMapper userMapper,
                          OwnerUpgradeService ownerUpgradeService,
                          PaymentMethodService paymentMethodService,
                          InvoiceService invoiceService,
                          PasswordEncoder passwordEncoder,
                          JdbcTemplate jdbcTemplate,
                          @Value("${julnow.demo.password}") String password) {
        this.userMapper = userMapper;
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
        TENANTS.forEach(this::addTenant);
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
        boolean onTrial = userMapper.findById(owner.id())
                .filter(user -> owner.email().equalsIgnoreCase(user.getEmail()))
                .filter(user -> user.getStatus() == UserStatus.ACTIVE)
                .isPresent()
                && Boolean.TRUE.equals(jdbcTemplate.queryForObject("""
                        SELECT EXISTS (SELECT 1 FROM subscriptions
                                       WHERE user_id = ? AND plan_code = 'TRIAL' AND status = 'TRIALING')""",
                        Boolean.class, owner.id()));
        if (!onTrial) {
            return;
        }
        long invoiceId = invoiceService.checkout(owner.id(), Plan.PRO).id();
        invoiceService.pay(owner.id(), invoiceId, goodCard(owner.id()));
        log.info("The demo owner {} is on PRO now", owner.email());
    }

    private Long goodCard(long ownerId) {
        return paymentMethodService.findAll(ownerId).items().stream()
                .filter(card -> TEST_CARD.endsWith(card.last4()))
                .findFirst()
                .orElseGet(() -> paymentMethodService.add(ownerId, new PaymentMethodRequest(TEST_CARD, 12, 2099)))
                .id();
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

    // On a new database the normal ids would reach the fixed id one day. Never moves the sequence back
    private void moveSequencePast(long id) {
        jdbcTemplate.queryForList(
                "SELECT setval('users_id_seq', ?) FROM users_id_seq WHERE last_value < ?", id, id);
    }

    private record DemoOwner(long id, String fullName, String email) {
    }

    private record DemoTenant(String fullName, String email) {
    }
}
