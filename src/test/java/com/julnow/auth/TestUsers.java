package com.julnow.auth;

import java.sql.Timestamp;
import java.time.Instant;

import org.springframework.jdbc.core.JdbcTemplate;

// Users for the tests of the admin users API. Every email ends with @users.test
public final class TestUsers {

    private TestUsers() {
    }

    // The email is the name with dots: "Sok Dara" is sok.dara@users.test
    public static long insert(JdbcTemplate jdbc, String fullName, String role) {
        return insert(jdbc, fullName, fullName.toLowerCase().replace(' ', '.') + "@users.test", role);
    }

    public static long insert(JdbcTemplate jdbc, String fullName, String email, String role) {
        return jdbc.queryForObject("insert into users (full_name, email, password_hash, role, email_verified) "
                + "values (?, ?, 'not-used', ?, true) returning id", Long.class, fullName, email, role);
    }

    public static long insertAdmin(JdbcTemplate jdbc, String username, String roleCode) {
        return jdbc.queryForObject("insert into users (full_name, email, password_hash, role, username, "
                + "admin_role_code, email_verified) values (?, ?, 'not-used', 'ADMIN', ?, ?, true) returning id",
                Long.class, "T74x " + username, username + "@users.test", username, roleCode);
    }

    public static long addSubscription(JdbcTemplate jdbc, long userId, String planCode, String status) {
        return jdbc.queryForObject("insert into subscriptions (user_id, plan_code, status, started_at, "
                + "current_period_end) values (?, ?, ?, '2026-12-01T00:00:00Z', '2026-12-31T00:00:00Z') returning id",
                Long.class, userId, planCode, status);
    }

    public static void addInvoice(JdbcTemplate jdbc, long subscriptionId, String status, String createdAt) {
        jdbc.update("insert into invoices (subscription_id, plan_code, amount, status, period_start, period_end, "
                + "created_at) values (?, 'PRO', 29, ?, '2026-12-01', '2026-12-31', ?)",
                subscriptionId, status, Timestamp.from(Instant.parse(createdAt)));
    }

    public static void addReport(JdbcTemplate jdbc, long reporterId, String targetType, long targetId, String status) {
        jdbc.update("insert into reports (reporter_id, target_type, target_id, reason, status) "
                + "values (?, ?, ?, 'SCAM', ?)", reporterId, targetType, targetId, status);
    }

    public static void addRefreshToken(JdbcTemplate jdbc, long userId, String hash) {
        jdbc.update("insert into refresh_tokens (user_id, token_hash, expires_at) "
                + "values (?, ?, now() + interval '30 days')", userId, hash);
    }

    // Audit logs, payments, invoices and subscriptions first, their foreign keys don't cascade
    public static void deleteAll(JdbcTemplate jdbc) {
        String ids = "(select id from users where email like '%@users.test')";
        jdbc.update("delete from audit_logs where admin_id in " + ids);
        jdbc.update("delete from payments where invoice_id in (select i.id from invoices i "
                + "join subscriptions s on s.id = i.subscription_id where s.user_id in " + ids + ")");
        jdbc.update("delete from invoices where subscription_id in "
                + "(select id from subscriptions where user_id in " + ids + ")");
        jdbc.update("delete from subscriptions where user_id in " + ids);
        jdbc.update("delete from users where email like '%@users.test'");
    }
}
