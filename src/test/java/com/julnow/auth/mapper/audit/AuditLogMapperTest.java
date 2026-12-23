package com.julnow.auth.mapper.audit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.boot.test.autoconfigure.MybatisTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import com.julnow.auth.TestUsers;
import com.julnow.auth.model.audit.AuditAction;
import com.julnow.auth.model.audit.AuditTargetType;

// Runs against the local Postgres, every test is rolled back
@MybatisTest
@ImportAutoConfiguration(FlywayAutoConfiguration.class)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
class AuditLogMapperTest {

    @Autowired
    private AuditLogMapper auditLogMapper;

    @Autowired
    private JdbcTemplate jdbc;

    private long adminId;

    @BeforeEach
    void addAdmin() {
        adminId = TestUsers.insertAdmin(jdbc, "audit.admin", "SUPPORT");
    }

    @Test
    void rowIsSaved() {
        auditLogMapper.insert(adminId, AuditAction.SUSPEND_USER, AuditTargetType.USER, 12L, "Fake listings");

        Map<String, Object> row = jdbc.queryForMap("select * from audit_logs where admin_id = ?", adminId);
        assertEquals("SUSPEND_USER", row.get("action"));
        assertEquals("USER", row.get("target_type"));
        assertEquals(12L, row.get("target_id"));
        assertEquals("Fake listings", row.get("detail"));
        assertNotNull(row.get("created_at"));
    }

    @Test
    void detailCanBeEmpty() {
        auditLogMapper.insert(adminId, AuditAction.REACTIVATE_USER, AuditTargetType.USER, 12L, null);

        assertNull(jdbc.queryForObject("select detail from audit_logs where admin_id = ?", String.class, adminId));
    }

    @Test
    void everyTargetTypeOfTheEnumIsAllowed() {
        for (AuditTargetType type : AuditTargetType.values()) {
            auditLogMapper.insert(adminId, AuditAction.SUSPEND_USER, type, 12L, null);
        }
        assertEquals(AuditTargetType.values().length, jdbc.queryForObject(
                "select count(*) from audit_logs where admin_id = ?", Integer.class, adminId));
    }

    @Test
    void otherTargetTypeIsRefused() {
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update("insert into audit_logs "
                + "(admin_id, action, target_type, target_id) values (?, 'SUSPEND_USER', 'PLAN', 12)", adminId));
    }

    @Test
    void adminWithAuditRowsCanNotBeDeleted() {
        auditLogMapper.insert(adminId, AuditAction.SUSPEND_USER, AuditTargetType.USER, 12L, "Fake listings");

        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("delete from users where id = ?", adminId));
    }
}
