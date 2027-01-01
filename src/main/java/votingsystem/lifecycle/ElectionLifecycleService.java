package votingsystem.lifecycle;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import votingsystem.board.BoardHash;
import votingsystem.crypto.ElGamalCiphertext;
import votingsystem.crypto.Hashes;
import votingsystem.identity.NationalIdNormalizer;
import votingsystem.identity.VoterKeyService;
import votingsystem.setup.ElectionStatus;
import votingsystem.setup.SetupExceptions;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Election lifecycle transitions, in-person override exclusions, and contest freeze.
 *
 * <p>Lifecycle: {@code SETUP -> OPEN -> CLOSED -> MIXING -> TALLIED}.
 * Exclusions and freezes only happen after the election is {@code CLOSED} and
 * before mixing starts for that contest.
 */
@Service
public class ElectionLifecycleService {

    public static class InvalidState extends RuntimeException {
        public InvalidState(String message) { super(message); }
    }

    public record ExclusionResult(UUID contestId, int submittedCount, int matchedCount) { }
    public record ElectionExclusionResult(UUID electionId, int submittedCount, int totalMatchedCount,
                                          List<ExclusionResult> contests) { }
    public record FreezeResult(UUID contestId, Instant frozenAt, String mixInputHash, int itemCount) { }
    public record MixInputItem(long seq, byte[] ciphertext, String receiptHash) { }

    private final JdbcTemplate jdbc;
    private final VoterKeyService keys;
    private final AuditLogService auditLog;

    public ElectionLifecycleService(JdbcTemplate jdbc, VoterKeyService keys, AuditLogService auditLog) {
        this.jdbc = jdbc;
        this.keys = keys;
        this.auditLog = auditLog;
    }

    @Transactional
    public void open(UUID electionId) {
        transition(electionId, ElectionStatus.SETUP, ElectionStatus.OPEN, "ELECTION_OPENED");
    }

    @Transactional
    public void close(UUID electionId) {
        transition(electionId, ElectionStatus.OPEN, ElectionStatus.CLOSED, "ELECTION_CLOSED");
    }

    private void transition(UUID electionId, ElectionStatus from, ElectionStatus to, String event) {
        int updated = jdbc.update(
            "UPDATE elections SET status = ?::election_status WHERE id = ? AND status = ?::election_status",
            to.name(), electionId, from.name());
        if (updated == 0) {
            String current = jdbc.query(
                "SELECT status::text FROM elections WHERE id = ?",
                rs -> rs.next() ? rs.getString(1) : null, electionId);
            if (current == null) throw new SetupExceptions.NotFound("election", electionId);
            throw new InvalidState("Cannot transition election " + electionId + " from " + current + " to " + to);
        }
        auditLog.record(event, Map.of("electionId", electionId.toString(), "from", from.name(), "to", to.name()));
    }

    /**
     * Imports a list of citizens who voted in person for one contest, marking any
     * matching online ballot as {@code EXCLUDED_IN_PERSON}.
     *
     * <p>Returns only counts (never which IDs matched) so the admin cannot probe
     * who voted online.
     */
    @Transactional
    public ExclusionResult importExclusions(UUID contestId, List<String> rawNationalIds) {
        if (rawNationalIds == null) throw new IllegalArgumentException("nationalIds list is required");

        var contestRow = jdbc.query("""
            SELECT e.id AS eid, e.status::text AS status, c.frozen_at
            FROM contests c JOIN elections e ON e.id = c.election_id
            WHERE c.id = ? FOR SHARE""",
            rs -> rs.next() ? Map.of(
                "eid", rs.getObject("eid", UUID.class),
                "status", rs.getString("status"),
                "frozen", rs.getTimestamp("frozen_at") != null) : null,
            contestId);
        if (contestRow == null) throw new SetupExceptions.NotFound("contest", contestId);
        String status = (String) contestRow.get("status");
        if (!ElectionStatus.CLOSED.name().equals(status) && !ElectionStatus.MIXING.name().equals(status)) {
            throw new InvalidState("Exclusions require election to be CLOSED (was " + status + ")");
        }
        if (Boolean.TRUE.equals(contestRow.get("frozen"))) {
            throw new InvalidState("Contest " + contestId + " is already frozen");
        }

        // Normalize all IDs up front before modifying anything.
        Set<String> uniqueKeys = new LinkedHashSet<>();
        for (String raw : rawNationalIds) {
            uniqueKeys.add(keys.voterKey(NationalIdNormalizer.normalize(raw)));
        }

        int matched = 0;
        for (String vk : uniqueKeys) {
            matched += jdbc.update("""
                UPDATE signed_ballots SET status = 'EXCLUDED_IN_PERSON'
                WHERE contest_id = ? AND voter_key = ? AND status = 'ACCEPTED'""",
                contestId, vk);
        }

        int submitted = rawNationalIds.size();
        jdbc.update("""
            INSERT INTO exclusion_imports (contest_id, submitted_count, matched_count)
            VALUES (?, ?, ?)""", contestId, submitted, matched);

        auditLog.record("EXCLUSIONS_IMPORTED", Map.of(
            "electionId", contestRow.get("eid").toString(),
            "contestId", contestId.toString(),
            "submittedCount", submitted,
            "matchedCount", matched));
        return new ExclusionResult(contestId, submitted, matched);
    }

    /** Convenience method to apply an in-person exclusion list across all unfrozen contests in an election. */
    @Transactional
    public ElectionExclusionResult importElectionExclusions(UUID electionId, List<String> rawNationalIds) {
        String status = jdbc.query(
            "SELECT status::text FROM elections WHERE id = ?",
            rs -> rs.next() ? rs.getString(1) : null, electionId);
        if (status == null) throw new SetupExceptions.NotFound("election", electionId);
        if (!ElectionStatus.CLOSED.name().equals(status) && !ElectionStatus.MIXING.name().equals(status)) {
            throw new InvalidState("Exclusions require election to be CLOSED (was " + status + ")");
        }
        List<UUID> contestIds = jdbc.queryForList(
            "SELECT id FROM contests WHERE election_id = ? AND frozen_at IS NULL ORDER BY name",
            UUID.class, electionId);
        List<ExclusionResult> results = contestIds.stream()
            .map(cid -> importExclusions(cid, rawNationalIds))
            .toList();
        int totalMatched = results.stream().mapToInt(ExclusionResult::matchedCount).sum();
        return new ElectionExclusionResult(electionId, rawNationalIds.size(), totalMatched, results);
    }

    /**
     * Fixes the mix input for one contest: all {@code ACCEPTED} bulletin board
     * entries (excluding {@code EXCLUDED_IN_PERSON}), ordered by {@code seq}.
     * Sets {@code frozen_at} and {@code mix_input_hash} atomically and moves
     * the election from {@code CLOSED} to {@code MIXING}.
     */
    @Transactional
    public FreezeResult freezeContest(UUID contestId) {
        var row = jdbc.query("""
            SELECT e.id AS eid, e.status::text AS status, c.frozen_at
            FROM contests c JOIN elections e ON e.id = c.election_id
            WHERE c.id = ? FOR UPDATE OF c""",
            rs -> rs.next() ? new LinkedHashMap<String, Object>() {{
                put("eid", rs.getObject("eid", UUID.class));
                put("status", rs.getString("status"));
                put("frozen", rs.getTimestamp("frozen_at") != null);
            }} : null,
            contestId);
        if (row == null) throw new SetupExceptions.NotFound("contest", contestId);
        String status = (String) row.get("status");
        if (!ElectionStatus.CLOSED.name().equals(status) && !ElectionStatus.MIXING.name().equals(status)) {
            throw new InvalidState("Cannot freeze contest while election is " + status);
        }
        if (Boolean.TRUE.equals(row.get("frozen"))) {
            throw new InvalidState("Contest " + contestId + " is already frozen");
        }

        // Lock board head to guarantee no concurrent cast can be in flight.
        jdbc.queryForObject("SELECT seq FROM board_heads WHERE contest_id = ? FOR UPDATE", Long.class, contestId);

        UUID electionId = (UUID) row.get("eid");
        applyInPersonList(electionId, contestId);

        List<MixInputItem> items = mixInputItems(contestId);
        String mixInputHash = computeMixInputHash(contestId, items);

        Timestamp frozenTs = jdbc.queryForObject("""
            UPDATE contests SET frozen_at = now(), mix_input_hash = ?
            WHERE id = ? AND frozen_at IS NULL
            RETURNING frozen_at""",
            Timestamp.class, mixInputHash, contestId);

        jdbc.update("""
            UPDATE elections SET status = 'MIXING'::election_status
            WHERE id = ? AND status = 'CLOSED'::election_status""", electionId);

        auditLog.record("CONTEST_FROZEN", Map.of(
            "electionId", electionId.toString(),
            "contestId", contestId.toString(),
            "mixInputHash", mixInputHash,
            "itemCount", items.size()));

        return new FreezeResult(contestId, frozenTs.toInstant(), mixInputHash, items.size());
    }

    /**
     * Leaves out of this contest's count the online ballots of everyone on the
     * election's in-person list ({@link InPersonVotersService}): an in-person
     * vote outweighs an online one. Recorded like an imported exclusion list,
     * as counts only, so the public board shows how many ballots were left out.
     */
    private void applyInPersonList(UUID electionId, UUID contestId) {
        Integer listed = jdbc.queryForObject(
            "SELECT count(*) FROM in_person_voters WHERE election_id = ?", Integer.class, electionId);
        if (listed == null || listed == 0) return;
        int matched = jdbc.update("""
            UPDATE signed_ballots SET status = 'EXCLUDED_IN_PERSON'
            WHERE contest_id = ? AND status = 'ACCEPTED'
              AND voter_key IN (SELECT voter_key FROM in_person_voters WHERE election_id = ?)""",
            contestId, electionId);
        jdbc.update("INSERT INTO exclusion_imports (contest_id, submitted_count, matched_count) VALUES (?, ?, ?)",
            contestId, listed, matched);
        auditLog.record("IN_PERSON_LIST_APPLIED", Map.of(
            "electionId", electionId.toString(), "contestId", contestId.toString(),
            "listedCount", listed, "excludedCount", matched));
    }

    /** Public deterministic mix-input hash formula, recomputable by verifiers from the board + exclusions. */
    public static String computeMixInputHash(UUID contestId, List<MixInputItem> items) {
        StringBuilder sb = new StringBuilder("voting-system:mix-input:v1|")
            .append(contestId).append('|').append(items.size());
        for (MixInputItem item : items) {
            sb.append('|').append(item.seq()).append(':').append(item.receiptHash());
        }
        return Hashes.sha256Hex(sb.toString());
    }

    /** Public deterministic hash of a mix stage's ciphertext list. */
    public static String computeStageHash(UUID contestId, List<ElGamalCiphertext> items) {
        StringBuilder sb = new StringBuilder("voting-system:mix-stage:v1|")
            .append(contestId).append('|').append(items.size());
        for (ElGamalCiphertext ct : items) {
            sb.append('|').append(BoardHash.receipt(ct.withoutProof().toBytes()));
        }
        return Hashes.sha256Hex(sb.toString());
    }

    public List<MixInputItem> mixInputItems(UUID contestId) {
        return jdbc.query("""
            SELECT b.seq, b.ciphertext, b.receipt_hash
            FROM bulletin_board b
            JOIN signed_ballots s ON s.contest_id = b.contest_id AND s.board_seq = b.seq
            WHERE b.contest_id = ? AND s.status = 'ACCEPTED'
            ORDER BY b.seq""",
            (rs, n) -> new MixInputItem(rs.getLong(1), rs.getBytes(2), rs.getString(3)),
            contestId);
    }
}
