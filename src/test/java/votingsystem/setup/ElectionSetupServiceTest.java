package votingsystem.setup;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import votingsystem.PostgresTestBase;
import votingsystem.crypto.Hashes;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests the JPA setup layer against the real schema. The Spring context only
 * starts if Hibernate's ddl-auto=validate accepts every entity, so every test
 * here also proves the entities match the Flyway tables.
 */
class ElectionSetupServiceTest extends PostgresTestBase {

    @Autowired ElectionSetupService setup;
    @Autowired JdbcTemplate jdbc;

    Election election;
    String sofia;
    String plovdiv;

    @BeforeEach
    void createElection() {
        Instant opens = Instant.now().plus(1, ChronoUnit.DAYS);
        election = setup.createElection("Local elections", opens, opens.plus(1, ChronoUnit.DAYS),
            "{\"p\":\"23\",\"q\":\"11\",\"g\":\"4\"}", "abcdef0123");
        // District ids must be unique across tests, which share one database.
        String suffix = UUID.randomUUID().toString().substring(0, 6);
        sofia = setup.createDistrict("SOF" + suffix, "Sofia " + suffix, "MUNICIPALITY").getId();
        plovdiv = setup.createDistrict("PDV" + suffix, "Plovdiv " + suffix, "MUNICIPALITY").getId();
    }

    @Test
    void newElectionStartsInSetupWithComputedFingerprint() {
        Election loaded = setup.election(election.getId());
        assertThat(loaded.getStatus()).isEqualTo(ElectionStatus.SETUP);
        assertThat(loaded.getKeyFingerprint()).isEqualTo(Hashes.sha256Hex("abcdef0123"));
        assertThat(loaded.getCreatedAt()).isNotNull();       // DB default, read back by JPA
        assertThat(loaded.getGroupParams()).contains("\"g\"");
    }

    @Test
    void addingAContestAlsoStartsItsBoardChain() {
        Contest mayor = setup.addContest(election.getId(), sofia, "Mayor", "MAYOR");

        String expectedGenesis = Hashes.sha256Hex(election.getKeyFingerprint() + ":" + mayor.getId());
        assertThat(mayor.getGenesisHash()).isEqualTo(expectedGenesis);

        var head = jdbc.queryForMap("SELECT seq, hash FROM board_heads WHERE contest_id = ?", mayor.getId());
        assertThat(head.get("seq")).isEqualTo(0L);
        assertThat(head.get("hash")).isEqualTo(expectedGenesis);
    }

    @Test
    void votersSeeOnlyTheirOwnDistrictsContests() {
        setup.addContest(election.getId(), sofia, "Mayor", "MAYOR");
        setup.addContest(election.getId(), sofia, "Council", "COUNCIL");
        setup.addContest(election.getId(), plovdiv, "Mayor", "MAYOR");

        assertThat(setup.contestsFor(election.getId(), sofia))
            .extracting(c -> c.getDistrict().getId() + "/" + c.getName())
            .containsExactly(sofia + "/Council", sofia + "/Mayor");
        assertThat(setup.contestsFor(election.getId(), plovdiv)).hasSize(1);
    }

    @Test
    void candidateCrud() {
        Contest mayor = setup.addContest(election.getId(), sofia, "Mayor", "MAYOR");
        setup.addCandidate(mayor.getId(), (short) 2, "Bob");
        setup.addCandidate(mayor.getId(), (short) 1, "Alice");
        setup.relabelCandidate(mayor.getId(), (short) 2, "Robert");
        setup.addCandidate(mayor.getId(), (short) 3, "Carol");
        setup.removeCandidate(mayor.getId(), (short) 3);

        assertThat(setup.candidates(mayor.getId()))
            .extracting(c -> c.getCode() + "=" + c.getLabel())
            .containsExactly("1=Alice", "2=Robert");
    }

    @Test
    void contestCanBeRenamedAndDeletedDuringSetup() {
        Contest c = setup.addContest(election.getId(), sofia, "Mayr", "MAYOR");
        setup.addCandidate(c.getId(), (short) 1, "Alice");
        setup.renameContest(c.getId(), "Mayor");
        assertThat(setup.contestsFor(election.getId(), sofia)).extracting(Contest::getName).containsExactly("Mayor");

        setup.deleteContest(c.getId());
        assertThat(setup.contestsFor(election.getId(), sofia)).isEmpty();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM board_heads WHERE contest_id = ?", Long.class, c.getId()))
            .isZero();
    }

    @Test
    void setupIsLockedOnceTheElectionOpens() {
        Contest mayor = setup.addContest(election.getId(), sofia, "Mayor", "MAYOR");
        setup.addCandidate(mayor.getId(), (short) 1, "Alice");

        // Lifecycle changes are plain SQL; simulate opening here.
        jdbc.update("UPDATE elections SET status = 'OPEN' WHERE id = ?", election.getId());

        assertThatThrownBy(() -> setup.addCandidate(mayor.getId(), (short) 2, "Bob"))
            .isInstanceOf(SetupExceptions.SetupLocked.class);
        assertThatThrownBy(() -> setup.relabelCandidate(mayor.getId(), (short) 1, "Eve"))
            .isInstanceOf(SetupExceptions.SetupLocked.class);
        assertThatThrownBy(() -> setup.removeCandidate(mayor.getId(), (short) 1))
            .isInstanceOf(SetupExceptions.SetupLocked.class);
        assertThatThrownBy(() -> setup.addContest(election.getId(), sofia, "Council", "COUNCIL"))
            .isInstanceOf(SetupExceptions.SetupLocked.class);
        assertThatThrownBy(() -> setup.renameElection(election.getId(), "Changed"))
            .isInstanceOf(SetupExceptions.SetupLocked.class);

        assertThat(setup.candidates(mayor.getId())).extracting(Candidate::getLabel).containsExactly("Alice");
    }

    @Test
    void jpaCannotChangeTheStatusColumn() {
        // The entity maps status with updatable = false, so even a rename (which
        // makes Hibernate write an UPDATE) never touches status.
        jdbc.update("UPDATE elections SET status = 'SETUP' WHERE id = ?", election.getId());
        setup.renameElection(election.getId(), "Renamed");
        assertThat(jdbc.queryForObject("SELECT status::text FROM elections WHERE id = ?", String.class,
            election.getId())).isEqualTo("SETUP");
        assertThat(setup.election(election.getId()).getName()).isEqualTo("Renamed");
    }

    @Test
    void invalidInputIsRejected() {
        Instant t = Instant.now();
        assertThatThrownBy(() -> setup.createElection("x", t, t, "{}", "pk"))
            .isInstanceOf(IllegalArgumentException.class);
        Contest mayor = setup.addContest(election.getId(), sofia, "Mayor", "MAYOR");
        assertThatThrownBy(() -> setup.addCandidate(mayor.getId(), (short) 0, "Zero"))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> setup.addContest(election.getId(), "NOPE", "Mayor", "MAYOR"))
            .isInstanceOf(SetupExceptions.NotFound.class);
    }
}
