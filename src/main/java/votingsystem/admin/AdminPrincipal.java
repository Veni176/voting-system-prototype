package votingsystem.admin;

import java.time.Instant;
import java.util.UUID;

/**
 * The administrator behind the current admin request. Set as a request
 * attribute by {@code AdminAuthInterceptor}; never holds the personal number,
 * so it can go into the operations log.
 */
public record AdminPrincipal(long id, String name, UUID sessionId, Instant expiresAt) {

    public static final String REQUEST_ATTRIBUTE = "votingsystem.admin.AdminPrincipal";

    /** How the operations log names this admin. */
    public String logName() {
        return name + " (админ №" + id + ")";
    }
}
