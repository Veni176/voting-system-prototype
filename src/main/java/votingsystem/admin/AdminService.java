package votingsystem.admin;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import votingsystem.identity.NationalIdNormalizer;
import votingsystem.lifecycle.AuditLogService;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The administrator list and admin sessions.
 *
 * <p>The first admins come from {@code voting.admin.bootstrap} at every
 * startup (added if missing, never removed by it). After that, admins manage
 * the list themselves. An admin can't remove themselves, and the last admin
 * can't be removed, so the portal can't be locked by accident.
 */
@Service
public class AdminService implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminService.class);

    public static class NotAnAdmin extends RuntimeException {
        public NotAnAdmin() { super("Not an administrator"); }
    }

    public static class AdminRuleViolation extends RuntimeException {
        public AdminRuleViolation(String message) { super(message); }
    }

    /** One entry of the admin list as admins see it (the personal number is shown masked). */
    public record AdminView(long id, String name, String nationalIdMasked, Instant addedAt, String addedBy) { }

    private final JdbcTemplate jdbc;
    private final AdminProperties props;
    private final AuditLogService auditLog;

    public AdminService(JdbcTemplate jdbc, AdminProperties props, AuditLogService auditLog) {
        this.jdbc = jdbc;
        this.props = props;
        this.auditLog = auditLog;
    }

    // --------------------------------------------------------------- bootstrap

    @Override
    public void run(ApplicationArguments args) {
        for (AdminProperties.BootstrapAdmin b : props.bootstrapAdmins()) {
            String egn = b.nationalId(), name = b.name();
            int added = jdbc.update("""
                INSERT INTO administrators (national_id, name) VALUES (?, ?)
                ON CONFLICT (national_id) DO NOTHING""", egn, name);
            if (added > 0) {
                log.info("Added bootstrap administrator {}", name);
                auditLog.record("ADMIN_ADDED", Map.of("admin", name, "source", "setting"));
            }
        }
        Long count = jdbc.queryForObject("SELECT count(*) FROM administrators", Long.class);
        if (count == null || count == 0) {
            log.warn("There are no administrators. Set VOTING_BOOTSTRAP_ADMINS=\"EGN:Name\" to create the first one.");
        }
    }

    // ----------------------------------------------------------------- the list

    public Optional<Long> adminIdFor(String nationalId) {
        return jdbc.queryForList("SELECT id FROM administrators WHERE national_id = ?", Long.class, nationalId)
            .stream().findFirst();
    }

    public List<AdminView> list() {
        return jdbc.query("""
            SELECT a.id, a.name, a.national_id, a.added_at, b.name
            FROM administrators a LEFT JOIN administrators b ON b.id = a.added_by
            ORDER BY a.name, a.id""",
            (rs, n) -> new AdminView(rs.getLong(1), rs.getString(2), mask(rs.getString(3)),
                rs.getTimestamp(4).toInstant(), rs.getString(5)));
    }

    @Transactional
    public AdminView add(String nationalIdAsWritten, String name, AdminPrincipal by) {
        String egn = NationalIdNormalizer.normalize(nationalIdAsWritten);
        if (name == null || name.isBlank()) throw new IllegalArgumentException("Name is required");
        List<Long> ids = jdbc.queryForList("""
            INSERT INTO administrators (national_id, name, added_by) VALUES (?, ?, ?)
            ON CONFLICT (national_id) DO NOTHING RETURNING id""", Long.class, egn, name.trim(), by.id());
        if (ids.isEmpty()) throw new AdminRuleViolation("This person is already an administrator");
        auditLog.record("ADMIN_ADDED", Map.of("admin", name.trim()));
        return list().stream().filter(a -> a.id() == ids.get(0)).findFirst().orElseThrow();
    }

    @Transactional
    public void remove(long adminId, AdminPrincipal by) {
        if (adminId == by.id()) throw new AdminRuleViolation("You cannot remove yourself");
        Long count = jdbc.queryForObject("SELECT count(*) FROM administrators", Long.class);
        if (count != null && count <= 1) throw new AdminRuleViolation("The last administrator cannot be removed");
        List<String> names = jdbc.queryForList("SELECT name FROM administrators WHERE id = ?", String.class, adminId);
        if (names.isEmpty()) throw new AdminRuleViolation("No such administrator");
        // Their admin sessions go with them (ON DELETE CASCADE), so access ends at once.
        jdbc.update("DELETE FROM administrators WHERE id = ?", adminId);
        auditLog.record("ADMIN_REMOVED", Map.of("admin", names.get(0)));
    }

    // ----------------------------------------------------------------- sessions

    public AdminPrincipal createSession(long adminId) {
        UUID id = UUID.randomUUID();
        Instant expires = Instant.now().plus(props.sessionTtl());
        jdbc.update("INSERT INTO admin_sessions (id, admin_id, expires_at) VALUES (?, ?, ?)",
            id, adminId, Timestamp.from(expires));
        String name = jdbc.queryForObject("SELECT name FROM administrators WHERE id = ?", String.class, adminId);
        return new AdminPrincipal(adminId, name, id, expires);
    }

    /** The admin behind a session, if the session exists, hasn't expired and the admin is still on the list. */
    public Optional<AdminPrincipal> findSession(UUID sessionId) {
        return jdbc.query("""
            SELECT a.id, a.name, s.id, s.expires_at
            FROM admin_sessions s JOIN administrators a ON a.id = s.admin_id
            WHERE s.id = ? AND s.expires_at > now()""",
            (rs, n) -> new AdminPrincipal(rs.getLong(1), rs.getString(2), rs.getObject(3, UUID.class),
                rs.getTimestamp(4).toInstant()),
            sessionId).stream().findFirst();
    }

    public void endSession(UUID sessionId) {
        jdbc.update("DELETE FROM admin_sessions WHERE id = ?", sessionId);
    }

    public int purgeExpiredSessions() {
        return jdbc.update("DELETE FROM admin_sessions WHERE expires_at <= now()");
    }

    static String mask(String egn) {
        return "******" + egn.substring(6);
    }
}
