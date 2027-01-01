package votingsystem.lifecycle;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Operations audit log ({@code audit_log} table).
 *
 * <p>Records lifecycle transitions, exclusion counts, freezes, mix stages,
 * decryption shares, and retention purges. Never stores IPs, national IDs, or voter keys.
 */
@Service
public class AuditLogService {

    private final JdbcTemplate jdbc;

    public AuditLogService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record LogEntry(long id, Instant at, String event, String details) { }

    /**
     * Records an event. When it happens inside an admin request, the admin's
     * name and admin number are added as {@code by}; events from the clock
     * (automatic opening and closing) are marked {@code by: system}.
     */
    public void record(String event, Map<String, Object> details) {
        Map<String, Object> withActor = new java.util.LinkedHashMap<>(details == null ? Map.of() : details);
        withActor.putIfAbsent("by", currentActor());
        String json = toJson(withActor);
        jdbc.update("INSERT INTO audit_log (event, details) VALUES (?, ?::jsonb)", event, json);
    }

    public List<LogEntry> recent(int limit) {
        return jdbc.query("""
            SELECT id, at, event, details::text
            FROM audit_log ORDER BY id DESC LIMIT ?""",
            (rs, n) -> new LogEntry(
                rs.getLong(1),
                rs.getTimestamp(2).toInstant(),
                rs.getString(3),
                rs.getString(4)),
            Math.max(1, Math.min(limit, 500)));
    }

    public List<LogEntry> forContestOrElection(UUID id) {
        return jdbc.query("""
            SELECT id, at, event, details::text
            FROM audit_log
            WHERE details->>'electionId' = ? OR details->>'contestId' = ?
            ORDER BY id ASC""",
            (rs, n) -> new LogEntry(
                rs.getLong(1),
                rs.getTimestamp(2).toInstant(),
                rs.getString(3),
                rs.getString(4)),
            id.toString(), id.toString());
    }

    private static String currentActor() {
        var attrs = org.springframework.web.context.request.RequestContextHolder.getRequestAttributes();
        if (attrs != null) {
            Object a = attrs.getAttribute(votingsystem.admin.AdminPrincipal.REQUEST_ATTRIBUTE,
                org.springframework.web.context.request.RequestAttributes.SCOPE_REQUEST);
            if (a instanceof votingsystem.admin.AdminPrincipal p) return p.logName();
        }
        return "system";
    }

    private static String toJson(Map<String, Object> map) {
        if (map == null || map.isEmpty()) return "{}";
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (var e : map.entrySet()) {
            if (!first) sb.append(',');
            first = false;
            sb.append('"').append(escape(e.getKey())).append("\":");
            Object v = e.getValue();
            if (v == null) sb.append("null");
            else if (v instanceof Number || v instanceof Boolean) sb.append(v);
            else sb.append('"').append(escape(v.toString())).append('"');
        }
        sb.append('}');
        return sb.toString();
    }

    private static String escape(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
