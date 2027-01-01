package votingsystem.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.support.TransactionTemplate;
import votingsystem.PostgresTestBase;
import votingsystem.lifecycle.MaintenanceScheduler;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests segment-8 hardening controls:
 * <ul>
 *   <li>{@code public_reader} DB role can read public tables and is denied private tables</li>
 *   <li>{@link RateLimitFilter} enforces per-IP limits on auth endpoints</li>
 *   <li>{@link MaintenanceScheduler} purges expired sessions and unused nonces without deleting cast audit nonces</li>
 * </ul>
 */
class HardeningTest extends PostgresTestBase {

    @Autowired JdbcTemplate jdbc;
    @Autowired TransactionTemplate tx;
    @Autowired MaintenanceScheduler maintenance;

    @Test
    void publicReaderRoleCanReadPublicTablesAndIsDeniedPrivateTables() {
        tx.executeWithoutResult(status -> {
            jdbc.execute("SET LOCAL ROLE public_reader");
            assertThat(jdbc.queryForObject("SELECT count(*) FROM elections", Long.class)).isNotNull();
            assertThat(jdbc.queryForObject("SELECT count(*) FROM bulletin_board", Long.class)).isNotNull();
            assertThat(jdbc.queryForObject("SELECT count(*) FROM register", Long.class)).isNotNull();
            assertThat(jdbc.queryForObject("SELECT count(*) FROM tally", Long.class)).isNotNull();
        });

        // One transaction per check: after the first error PostgreSQL aborts the
        // transaction, so later statements in it would fail for the wrong reason.
        // The PostgreSQL message is in the root cause; Spring's own message differs.
        for (String priv : new String[]{"citizens", "sessions", "nonces", "signed_ballots", "audit_log"}) {
            assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
                jdbc.execute("SET LOCAL ROLE public_reader");
                jdbc.queryForObject("SELECT count(*) FROM " + priv, Long.class);
            }))
                .as("public_reader reading %s", priv)
                .isInstanceOf(DataAccessException.class)
                .rootCause().hasMessageContaining("permission denied");
        }
    }

    @Test
    void rateLimiterBlocksExcessiveAuthRequestsPerIp() throws Exception {
        RateLimitFilter filter = new RateLimitFilter(new HardeningProperties(2));
        for (int i = 0; i < 2; i++) {
            MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/auth/challenge");
            req.setRemoteAddr("198.51.100.10");
            MockHttpServletResponse res = new MockHttpServletResponse();
            filter.doFilter(req, res, (r, s) -> { });
            assertThat(res.getStatus()).isEqualTo(200);
        }

        MockHttpServletRequest blocked = new MockHttpServletRequest("POST", "/api/auth/challenge");
        blocked.setRemoteAddr("198.51.100.10");
        MockHttpServletResponse resBlocked = new MockHttpServletResponse();
        filter.doFilter(blocked, resBlocked, (r, s) -> { });
        assertThat(resBlocked.getStatus()).isEqualTo(429);

        // Different IP is unaffected
        MockHttpServletRequest otherIp = new MockHttpServletRequest("POST", "/api/auth/challenge");
        otherIp.setRemoteAddr("198.51.100.11");
        MockHttpServletResponse resOther = new MockHttpServletResponse();
        filter.doFilter(otherIp, resOther, (r, s) -> { });
        assertThat(resOther.getStatus()).isEqualTo(200);
    }

    @Test
    void rateLimiterForgetsPastMinutes() {
        RateLimitFilter filter = new RateLimitFilter(new HardeningProperties(100));
        for (int i = 0; i < 50; i++) {
            MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/auth/challenge");
            req.setRemoteAddr("203.0.113." + i);
            try {
                filter.doFilter(req, new MockHttpServletResponse(), (r, s) -> { });
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }
        assertThat(filter.trackedClients()).isEqualTo(50);
        // Counters from this minute survive; once the minute is over they're dropped.
        assertThat(filter.evictStale()).isZero();
        long nextMinute = java.time.Instant.now().getEpochSecond() / 60 + 1;
        assertThat(filter.evictOlderThan(nextMinute)).isEqualTo(50);
        assertThat(filter.trackedClients()).isZero();
    }

    @Test
    void maintenanceAlsoDeletesExpiredUsedNonces() {
        String usedExpired = "w".repeat(43);
        String usedValid = "x".repeat(43);
        jdbc.update("""
            INSERT INTO nonces (nonce, purpose, expires_at, used_at) VALUES
              (?, 'LOGIN', now() - interval '10 minutes', now() - interval '12 minutes'),
              (?, 'LOGIN', now() + interval '10 minutes', now())""",
            usedExpired, usedValid);

        maintenance.purgeExpired();

        assertThat(jdbc.queryForObject("SELECT count(*) FROM nonces WHERE nonce = ?", Long.class, usedExpired))
            .as("used + expired: no further purpose").isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM nonces WHERE nonce = ?", Long.class, usedValid))
            .as("used but not expired: kept, so a replay inside the TTL still finds it used").isEqualTo(1L);
    }

    @Test
    void maintenancePurgesExpiredUnusedNoncesAndExpiredSessions() {
        String unusedExpired = "u".repeat(43);
        String unusedValid = "v".repeat(43);
        jdbc.update("""
            INSERT INTO nonces (nonce, purpose, expires_at) VALUES
              (?, 'LOGIN', now() - interval '10 minutes'),
              (?, 'LOGIN', now() + interval '10 minutes')""",
            unusedExpired, unusedValid);

        UUID eid = UUID.randomUUID();
        jdbc.update("""
            INSERT INTO elections (id, name, opens_at, closes_at, group_params, public_key, key_fingerprint)
            VALUES (?, 'Sched', now(), now() + interval '1 day', '{}'::jsonb, 'pk', ?)""",
            eid, "a".repeat(64));
        jdbc.update("INSERT INTO districts (id, name, kind) VALUES ('D-SCHED', 'Sched Dist', 'MUNICIPALITY') ON CONFLICT DO NOTHING");

        UUID expiredSid = UUID.randomUUID();
        jdbc.update("""
            INSERT INTO sessions (id, voter_key, district_id, expires_at)
            VALUES (?, ?, 'D-SCHED', now() - interval '1 minute')""",
            expiredSid, "b".repeat(64));

        maintenance.purgeExpired();

        assertThat(jdbc.queryForObject(
            "SELECT count(*) FROM nonces WHERE nonce = ?", Long.class, unusedExpired)).isZero();
        assertThat(jdbc.queryForObject(
            "SELECT count(*) FROM nonces WHERE nonce = ?", Long.class, unusedValid)).isEqualTo(1L);
        assertThat(jdbc.queryForObject(
            "SELECT count(*) FROM sessions WHERE id = ?", Long.class, expiredSid)).isZero();
    }
}
