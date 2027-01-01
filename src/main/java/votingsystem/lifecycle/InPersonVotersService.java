package votingsystem.lifecycle;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import votingsystem.admin.AdminPrincipal;
import votingsystem.identity.IdentityException;
import votingsystem.identity.NationalIdNormalizer;
import votingsystem.identity.VoterKeyService;
import votingsystem.setup.SetupExceptions;
import votingsystem.voting.BallotService;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The list of people who voted in person, which an administrator fills in
 * while an election runs (the list itself reaches the admin from outside the
 * system). An in-person vote outweighs an online one, so when the election
 * closes, each listed person's online ballots are left out of the count
 * ({@link ElectionLifecycleService#freezeContest}).
 *
 * <p>Adding someone says nothing about whether they voted online: that is
 * only counted, in total, at close. The national ID is stored only as the
 * keyed hash that ballots use, plus a masked copy for the admin list.
 */
@Service
public class InPersonVotersService {

    public record Entry(long id, String nationalIdMasked, String addedBy, Instant addedAt) { }

    private final JdbcTemplate jdbc;
    private final VoterKeyService keys;
    private final BallotService ballots;
    private final AuditLogService auditLog;

    public InPersonVotersService(JdbcTemplate jdbc, VoterKeyService keys, BallotService ballots, AuditLogService auditLog) {
        this.jdbc = jdbc;
        this.keys = keys;
        this.ballots = ballots;
        this.auditLog = auditLog;
    }

    public List<Entry> list(UUID electionId) {
        requireElection(electionId);
        return jdbc.query("""
            SELECT id, national_id_masked, added_by, added_at FROM in_person_voters
            WHERE election_id = ? ORDER BY added_at DESC, id DESC""",
            (rs, n) -> new Entry(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getTimestamp(4).toInstant()),
            electionId);
    }

    @Transactional
    public Entry add(UUID electionId, String rawNationalId, AdminPrincipal by) {
        String egn;
        try {
            egn = NationalIdNormalizer.normalize(rawNationalId);
        } catch (IdentityException e) {
            throw new IllegalArgumentException("Invalid national ID");
        }
        requireRunning(electionId);

        // Only someone who votes in one of this election's areas can be on its list.
        String district = jdbc.query("SELECT district_id FROM citizens WHERE national_id = ?",
            rs -> rs.next() ? rs.getString(1) : null, egn);
        if (district == null) throw new SetupExceptions.NotFound("citizen", mask(egn));
        Boolean votesHere = jdbc.queryForObject(
            "SELECT EXISTS (SELECT 1 FROM contests WHERE election_id = ? AND district_id = ANY (?))",
            Boolean.class, electionId, ballots.areasOf(district).toArray(String[]::new));
        if (!Boolean.TRUE.equals(votesHere)) {
            throw new IllegalArgumentException("This person does not vote in this election");
        }

        Entry e = jdbc.query("""
            INSERT INTO in_person_voters (election_id, voter_key, national_id_masked, added_by)
            VALUES (?, ?, ?, ?)
            ON CONFLICT (election_id, voter_key) DO NOTHING
            RETURNING id, national_id_masked, added_by, added_at""",
            rs -> rs.next() ? new Entry(rs.getLong(1), rs.getString(2), rs.getString(3),
                rs.getTimestamp(4).toInstant()) : null,
            electionId, keys.voterKey(egn), mask(egn), by.logName());
        if (e == null) throw new ElectionLifecycleService.InvalidState("This person is already on the in-person list");
        auditLog.record("IN_PERSON_VOTER_ADDED", Map.of("electionId", electionId.toString(), "entry", e.id()));
        return e;
    }

    @Transactional
    public void remove(UUID electionId, long entryId) {
        requireRunning(electionId);
        int n = jdbc.update("DELETE FROM in_person_voters WHERE id = ? AND election_id = ?", entryId, electionId);
        if (n == 0) throw new SetupExceptions.NotFound("in-person entry", entryId);
        auditLog.record("IN_PERSON_VOTER_REMOVED", Map.of("electionId", electionId.toString(), "entry", entryId));
    }

    private void requireElection(UUID electionId) {
        Boolean exists = jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM elections WHERE id = ?)", Boolean.class, electionId);
        if (!Boolean.TRUE.equals(exists)) throw new SetupExceptions.NotFound("election", electionId);
    }

    /**
     * The list can change only while the election is OPEN. The row lock makes a
     * change and the clock's close wait for each other, so nothing is added after
     * the list has been applied.
     */
    private void requireRunning(UUID electionId) {
        String status = jdbc.query("SELECT status::text FROM elections WHERE id = ? FOR SHARE",
            rs -> rs.next() ? rs.getString(1) : null, electionId);
        if (status == null) throw new SetupExceptions.NotFound("election", electionId);
        if (!"OPEN".equals(status)) {
            throw new ElectionLifecycleService.InvalidState("The in-person list can only be changed while the election is running");
        }
    }

    static String mask(String egn) {
        return "******" + egn.substring(egn.length() - 4);
    }
}
