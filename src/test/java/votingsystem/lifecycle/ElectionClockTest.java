package votingsystem.lifecycle;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import votingsystem.PostgresTestBase;
import votingsystem.setup.ElectionSetupService;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Elections open and close by themselves at their start and end times. The
 * background clock is off in tests, so each test runs one tick by hand.
 */
class ElectionClockTest extends PostgresTestBase {

    @Autowired ElectionClock clock;
    @Autowired ElectionSetupService setup;
    @Autowired JdbcTemplate jdbc;

    String district() {
        String id = "C" + UUID.randomUUID().toString().substring(0, 6);
        setup.createDistrict(id, id, "MUNICIPALITY");
        return id;
    }

    UUID election(Instant opens, Instant closes) {
        return setup.createElection("Clock " + UUID.randomUUID(), opens, closes, "{}", "pk-" + UUID.randomUUID()).getId();
    }

    /** An election with one contest and one candidate: ready to open. */
    UUID readyElection(Instant opens, Instant closes) {
        UUID e = election(opens, closes);
        UUID contest = setup.addContest(e, district(), "Кмет", "MAYOR").getId();
        setup.addCandidate(contest, (short) 1, "Кандидат");
        return e;
    }

    String status(UUID election) {
        return jdbc.queryForObject("SELECT status::text FROM elections WHERE id = ?", String.class, election);
    }

    Instant now() { return Instant.now(); }

    @Test
    void anElectionOpensWhenItsStartTimeComes() {
        UUID e = readyElection(now().plus(1, ChronoUnit.HOURS), now().plus(5, ChronoUnit.HOURS));
        clock.tick();
        assertThat(status(e)).as("not yet").isEqualTo("SETUP");

        jdbc.update("UPDATE elections SET opens_at = now() - interval '1 second' WHERE id = ?", e);
        clock.tick();
        assertThat(status(e)).isEqualTo("OPEN");
        assertThat(jdbc.queryForObject(
            "SELECT count(*) FROM audit_log WHERE details->>'electionId' = ? AND event = 'ELECTION_OPENED' AND details->>'by' = 'system'",
            Long.class, e.toString())).isEqualTo(1);
    }

    @Test
    void anElectionClosesWhenItsEndTimeComes() {
        UUID e = readyElection(now().minus(1, ChronoUnit.HOURS), now().plus(1, ChronoUnit.HOURS));
        clock.tick();
        assertThat(status(e)).isEqualTo("OPEN");

        jdbc.update("UPDATE elections SET closes_at = now() - interval '1 second' WHERE id = ?", e);
        clock.tick();
        assertThat(status(e)).isEqualTo("CLOSED");
    }

    @Test
    void anIncompleteElectionStaysInSetup() {
        UUID noContests = election(now().minus(1, ChronoUnit.MINUTES), now().plus(1, ChronoUnit.HOURS));
        UUID noCandidates = election(now().minus(1, ChronoUnit.MINUTES), now().plus(1, ChronoUnit.HOURS));
        setup.addContest(noCandidates, district(), "Кмет", "MAYOR");

        clock.tick();
        assertThat(status(noContests)).isEqualTo("SETUP");
        assertThat(status(noCandidates)).isEqualTo("SETUP");
    }

    @Test
    void anElectionWhoseWholeWindowHasPassedIsNotOpened() {
        UUID e = readyElection(now().minus(2, ChronoUnit.HOURS), now().plus(1, ChronoUnit.HOURS));
        jdbc.update("UPDATE elections SET closes_at = now() - interval '1 hour' WHERE id = ?", e);
        clock.tick();
        assertThat(status(e)).isEqualTo("SETUP");
    }
}
