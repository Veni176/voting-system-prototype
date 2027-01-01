package votingsystem.lifecycle;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import votingsystem.auth.SessionService;
import votingsystem.config.RateLimitFilter;

/**
 * Periodic cleanup, every 5 minutes:
 * <ul>
 *   <li>expired voter sessions (their CAST nonces go with them, ON DELETE CASCADE)
 *       and expired admin sessions;</li>
 *   <li>every expired nonce, used or not. An expired nonce can never be
 *       consumed again, and a deleted one can't either, so this is safe
 *       for replay protection. Signature audits don't need them: the cast
 *       nonce is stored in {@code signed_ballots} since V3;</li>
 *   <li>rate-limiter counters from past minutes.</li>
 * </ul>
 */
@Component
public class MaintenanceScheduler {

    private final SessionService sessions;
    private final JdbcTemplate jdbc;
    private final RateLimitFilter rateLimit;
    private final votingsystem.admin.AdminService admins;

    public MaintenanceScheduler(SessionService sessions, JdbcTemplate jdbc, RateLimitFilter rateLimit,
                                votingsystem.admin.AdminService admins) {
        this.sessions = sessions;
        this.jdbc = jdbc;
        this.rateLimit = rateLimit;
        this.admins = admins;
    }

    public record Purged(int sessions, int nonces, int rateLimitEntries) { }

    @Scheduled(fixedDelayString = "PT5M")
    public void scheduledPurge() {
        purgeExpired();
    }

    public Purged purgeExpired() {
        int s = sessions.purgeExpired() + admins.purgeExpiredSessions();
        int n = jdbc.update("DELETE FROM nonces WHERE expires_at <= now()");
        int r = rateLimit.evictStale();
        return new Purged(s, n, r);
    }
}
