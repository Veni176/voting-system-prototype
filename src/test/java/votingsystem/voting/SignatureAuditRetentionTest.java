package votingsystem.voting;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import votingsystem.PostgresTestBase;
import votingsystem.auth.LoginService;
import votingsystem.auth.VoterSession;
import votingsystem.lifecycle.MaintenanceScheduler;
import votingsystem.mockeid.MockEidProvider;
import votingsystem.setup.ElectionSetupService;
import votingsystem.tally.TallyService;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Regression test for the cleanup bug: signature audits used to look up each
 * ballot's cast nonce in the nonces table, but those rows are deleted with the
 * voter's session by the maintenance job, so every audit after ~20 minutes
 * reported all ballots as invalid.
 */
class SignatureAuditRetentionTest extends PostgresTestBase {

    @Autowired ElectionSetupService setup;
    @Autowired JdbcTemplate jdbc;
    @Autowired MockEidProvider eid;
    @Autowired LoginService login;
    @Autowired CastService casting;
    @Autowired TallyService tally;
    @Autowired MaintenanceScheduler maintenance;

    @Test
    void signaturesStillVerifyAfterSessionsAndNoncesAreCleanedUp() {
        VotingFixture f = new VotingFixture(setup, jdbc, eid, login, casting);
        for (int i = 0; i < 3; i++) {
            String egn = f.newVoter(f.sofia);
            VoterSession s = f.logIn(egn);
            f.vote(s, egn, f.sofiaMayor.getId(), VotingFixture.fakeCiphertext());
        }
        assertThat(tally.auditSignedBallots(f.sofiaMayor.getId()).allVerified()).isTrue();

        // Every session of this election expires; the maintenance job runs.
        jdbc.update("UPDATE sessions SET expires_at = now() - interval '1 second'");
        jdbc.update("UPDATE nonces SET expires_at = now() - interval '1 second' WHERE contest_id = ?", f.sofiaMayor.getId());
        maintenance.purgeExpired();

        assertThat(jdbc.queryForObject("SELECT count(*) FROM nonces WHERE contest_id = ?", Long.class,
            f.sofiaMayor.getId())).as("cast nonces are gone").isZero();

        TallyService.SignatureAuditReport report = tally.auditSignedBallots(f.sofiaMayor.getId());
        assertThat(report.signedCount()).isEqualTo(3);
        assertThat(report.allVerified()).as("audit no longer depends on the nonces table").isTrue();
    }

    @Test
    void theStoredCastNonceIsTheOneThatWasSigned() {
        VotingFixture f = new VotingFixture(setup, jdbc, eid, login, casting);
        String egn = f.newVoter(f.sofia);
        VoterSession s = f.logIn(egn);
        byte[] ct = VotingFixture.fakeCiphertext();
        CastService.Prepared p = casting.prepare(s, f.sofiaMayor.getId(), votingsystem.board.BoardHash.receipt(ct));
        casting.cast(s, f.sofiaMayor.getId(), "qes", ct, p.nonce(), f.sign(egn, p.payload()));

        assertThat(jdbc.queryForObject("SELECT cast_nonce FROM signed_ballots WHERE contest_id = ?", String.class,
            f.sofiaMayor.getId())).isEqualTo(p.nonce());
    }
}
