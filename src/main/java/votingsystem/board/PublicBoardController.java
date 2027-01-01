package votingsystem.board;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

/**
 * Read-only endpoints for the bulletin board, exclusion counts/sequences, mix
 * stages, decryption shares, register, and tally.
 *
 * <p>The data is meant to be publishable, but for now only administrators can
 * read it: {@code WebConfig} puts these paths behind the admin login.
 *
 * <p>None of these endpoints touch private tables ({@code citizens}, {@code sessions},
 * {@code nonces}, {@code signed_ballots.voter_key}, {@code signed_ballots.signature},
 * or {@code audit_log}).
 */
@RestController
@RequestMapping("/api")
public class PublicBoardController {

    private final JdbcTemplate jdbc;
    private final BoardService board;

    public PublicBoardController(JdbcTemplate jdbc, BoardService board) {
        this.jdbc = jdbc;
        this.board = board;
    }

    public record ElectionSummary(UUID id, String name, String status, Instant opensAt, Instant closesAt,
                                  String keyFingerprint, String kind) { }

    public record CandidateInfo(short code, String label) { }

    public record ContestInfo(UUID id, String districtId, String districtName, String name, String kind,
                              String genesisHash, Instant frozenAt, String mixInputHash,
                              List<CandidateInfo> candidates) { }

    public record ElectionDetail(UUID id, String name, String status, Instant opensAt, Instant closesAt,
                                 String groupParams, String publicKey, String keyFingerprint,
                                 List<ContestInfo> contests, String kind) { }

    public record BoardHead(UUID contestId, String genesisHash, long seq, String hash,
                            Instant frozenAt, String mixInputHash, boolean chainIntact) { }

    public record BoardItem(long seq, String receiptHash, String prevHash, String entryHash,
                            String ciphertextBase64) { }

    public record BoardPage(UUID contestId, long total, long from, int limit, List<BoardItem> entries) { }

    public record ExclusionImportItem(int submittedCount, int matchedCount, Instant importedAt) { }

    public record ExclusionsView(UUID contestId, List<ExclusionImportItem> imports, List<Long> excludedSeqs) { }

    public record CeremonyView(int threshold, int totalTrustees, String commitmentsJson,
                               List<TrusteeKeyView> trusteeKeys) { }

    public record TrusteeKeyView(int trusteeIdx, String trustee, String publicShare) { }

    public record MixStageView(int stageNo, String trustee, String inputHash, String outputHash,
                               String proofJson, List<String> itemsJson) { }

    public record DecryptionShareView(int trusteeIdx, String trustee, String proofJson) { }

    public record MixView(UUID contestId, String mixInputHash, String groupParams, String publicKey,
                          CeremonyView ceremony, List<MixStageView> stages,
                          List<DecryptionShareView> decryptionShares) { }

    public record RegisterRow(int pos, String tracker, int candidateCode, String candidateLabel, String status) { }

    public record TallyCandidate(short code, String label, long votes) { }

    public record TallyView(UUID contestId, UUID electionId, String status, long totalValid,
                            long totalInvalid, long totalDuplicate, List<TallyCandidate> candidates) { }

    // ------------------------------------------------------------- elections

    @GetMapping("/elections")
    public List<ElectionSummary> elections() {
        return jdbc.query("""
            SELECT id, name, status::text, opens_at, closes_at, key_fingerprint, kind
            FROM elections ORDER BY created_at DESC""",
            (rs, n) -> new ElectionSummary(
                rs.getObject(1, UUID.class),
                rs.getString(2),
                rs.getString(3),
                rs.getObject(4, Timestamp.class).toInstant(),
                rs.getObject(5, Timestamp.class).toInstant(),
                rs.getString(6), rs.getString(7)));
    }

    @GetMapping("/election/current")
    public ElectionDetail currentElection() {
        UUID id = jdbc.query(
            "SELECT id FROM elections ORDER BY created_at DESC LIMIT 1",
            rs -> rs.next() ? rs.getObject(1, UUID.class) : null);
        if (id == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No elections found");
        return election(id);
    }

    @GetMapping("/elections/{id}")
    public ElectionDetail election(@PathVariable UUID id) {
        ElectionDetail head = jdbc.query("""
            SELECT id, name, status::text, opens_at, closes_at, group_params::text, public_key, key_fingerprint, kind
            FROM elections WHERE id = ?""",
            rs -> rs.next() ? new ElectionDetail(
                rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3),
                rs.getObject(4, Timestamp.class).toInstant(),
                rs.getObject(5, Timestamp.class).toInstant(),
                rs.getString(6), rs.getString(7), rs.getString(8), List.of(), rs.getString(9)) : null,
            id);
        if (head == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Election not found");

        List<ContestInfo> contests = jdbc.query("""
            SELECT c.id, c.district_id, d.name, c.name, c.kind, c.genesis_hash, c.frozen_at, c.mix_input_hash
            FROM contests c JOIN districts d ON d.id = c.district_id
            WHERE c.election_id = ?
            ORDER BY d.name, c.name""",
            (rs, n) -> {
                UUID cid = rs.getObject(1, UUID.class);
                Timestamp frozen = rs.getTimestamp(7);
                List<CandidateInfo> cands = jdbc.query(
                    "SELECT code, label FROM candidates WHERE contest_id = ? ORDER BY code",
                    (crs, cn) -> new CandidateInfo(crs.getShort(1), crs.getString(2)), cid);
                return new ContestInfo(cid, rs.getString(2), rs.getString(3), rs.getString(4),
                    rs.getString(5), rs.getString(6), frozen == null ? null : frozen.toInstant(),
                    rs.getString(8), cands);
            },
            id);

        return new ElectionDetail(head.id(), head.name(), head.status(), head.opensAt(), head.closesAt(),
            head.groupParams(), head.publicKey(), head.keyFingerprint(), contests, head.kind());
    }

    // --------------------------------------------------------- bulletin board

    @GetMapping("/board/{contestId}/head")
    public BoardHead head(@PathVariable UUID contestId) {
        BoardHead h = jdbc.query("""
            SELECT c.id, c.genesis_hash, bh.seq, bh.hash, c.frozen_at, c.mix_input_hash
            FROM contests c JOIN board_heads bh ON bh.contest_id = c.id
            WHERE c.id = ?""",
            rs -> {
                if (!rs.next()) return null;
                Timestamp frozen = rs.getTimestamp(5);
                return new BoardHead(rs.getObject(1, UUID.class), rs.getString(2),
                    rs.getLong(3), rs.getString(4),
                    frozen == null ? null : frozen.toInstant(), rs.getString(6), false);
            },
            contestId);
        if (h == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Contest not found");
        boolean intact = board.firstBrokenSeq(contestId) == -1;
        return new BoardHead(h.contestId(), h.genesisHash(), h.seq(), h.hash(),
            h.frozenAt(), h.mixInputHash(), intact);
    }

    @GetMapping("/board/{contestId}")
    public BoardPage entries(@PathVariable UUID contestId,
                             @RequestParam(defaultValue = "1") long from,
                             @RequestParam(defaultValue = "100") int limit) {
        int clamped = Math.max(1, Math.min(limit, 500));
        long start = Math.max(1L, from);
        Long total = jdbc.queryForObject(
            "SELECT count(*) FROM bulletin_board WHERE contest_id = ?", Long.class, contestId);
        Base64.Encoder b64 = Base64.getEncoder();
        List<BoardItem> items = jdbc.query("""
            SELECT seq, receipt_hash, prev_hash, entry_hash, ciphertext
            FROM bulletin_board
            WHERE contest_id = ? AND seq >= ?
            ORDER BY seq LIMIT ?""",
            (rs, n) -> new BoardItem(rs.getLong(1), rs.getString(2), rs.getString(3),
                rs.getString(4), b64.encodeToString(rs.getBytes(5))),
            contestId, start, clamped);
        return new BoardPage(contestId, total == null ? 0 : total, start, clamped, items);
    }

    @GetMapping("/board/{contestId}/entry/{receiptHash}")
    public BoardItem entryByReceipt(@PathVariable UUID contestId, @PathVariable String receiptHash) {
        Base64.Encoder b64 = Base64.getEncoder();
        BoardItem item = jdbc.query("""
            SELECT seq, receipt_hash, prev_hash, entry_hash, ciphertext
            FROM bulletin_board WHERE contest_id = ? AND receipt_hash = ?""",
            rs -> rs.next() ? new BoardItem(rs.getLong(1), rs.getString(2), rs.getString(3),
                rs.getString(4), b64.encodeToString(rs.getBytes(5))) : null,
            contestId, receiptHash);
        if (item == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Receipt not found");
        return item;
    }

    // ------------------------------------------------------------- exclusions

    @GetMapping({"/contests/{contestId}/exclusions", "/election/{contestId}/exclusions"})
    public ExclusionsView exclusions(@PathVariable UUID contestId) {
        List<ExclusionImportItem> imports = jdbc.query("""
            SELECT submitted_count, matched_count, imported_at
            FROM exclusion_imports WHERE contest_id = ? ORDER BY id""",
            (rs, n) -> new ExclusionImportItem(rs.getInt(1), rs.getInt(2),
                rs.getTimestamp(3).toInstant()),
            contestId);
        // Only board_seq numbers (zero voter identity) are exposed so verifiers can check mix_input_hash.
        List<Long> excludedSeqs = jdbc.queryForList("""
            SELECT board_seq FROM signed_ballots
            WHERE contest_id = ? AND status = 'EXCLUDED_IN_PERSON'
            ORDER BY board_seq""",
            Long.class, contestId);
        return new ExclusionsView(contestId, imports, excludedSeqs);
    }

    // -------------------------------------------------------------- mix & proofs

    @GetMapping({"/contests/{contestId}/mix", "/election/{contestId}/mix"})
    public MixView mix(@PathVariable UUID contestId) {
        var meta = jdbc.query("""
            SELECT c.election_id, c.mix_input_hash, e.group_params::text, e.public_key
            FROM contests c JOIN elections e ON e.id = c.election_id
            WHERE c.id = ?""",
            rs -> rs.next() ? new Object[]{
                rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4)
            } : null,
            contestId);
        if (meta == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Contest not found");

        UUID electionId = (UUID) meta[0];
        String mixInputHash = (String) meta[1];
        String groupParams = (String) meta[2];
        String publicKey = (String) meta[3];

        CeremonyView ceremony = jdbc.query("""
            SELECT threshold, total_trustees, commitments::text
            FROM trustee_ceremony WHERE election_id = ?""",
            rs -> {
                if (!rs.next()) return null;
                List<TrusteeKeyView> tkeys = jdbc.query("""
                    SELECT trustee_idx, trustee, public_share
                    FROM trustee_keys WHERE election_id = ? ORDER BY trustee_idx""",
                    (krs, kn) -> new TrusteeKeyView(krs.getInt(1), krs.getString(2), krs.getString(3)),
                    electionId);
                return new CeremonyView(rs.getInt(1), rs.getInt(2), rs.getString(3), tkeys);
            },
            electionId);

        List<MixStageView> stages = jdbc.query("""
            SELECT stage_no, trustee, input_hash, output_hash, proof
            FROM mix_stages WHERE contest_id = ? ORDER BY stage_no""",
            (rs, n) -> {
                int stageNo = rs.getInt(1);
                byte[] proofBytes = rs.getBytes(5);
                List<String> items = jdbc.queryForList("""
                    SELECT convert_from(ciphertext, 'UTF8') FROM mix_items
                    WHERE contest_id = ? AND stage_no = ? ORDER BY idx""",
                    String.class, contestId, stageNo);
                return new MixStageView(stageNo, rs.getString(2), rs.getString(3), rs.getString(4),
                    proofBytes == null ? null : new String(proofBytes, StandardCharsets.UTF_8), items);
            },
            contestId);

        List<DecryptionShareView> decShares = jdbc.query("""
            SELECT trustee_idx, trustee, proof FROM decryption_shares
            WHERE contest_id = ? ORDER BY trustee_idx""",
            (rs, n) -> new DecryptionShareView(rs.getInt(1), rs.getString(2),
                new String(rs.getBytes(3), StandardCharsets.UTF_8)),
            contestId);

        return new MixView(contestId, mixInputHash, groupParams, publicKey, ceremony, stages, decShares);
    }

    // -------------------------------------------------------- register & tally

    @GetMapping("/register/{contestId}")
    public List<RegisterRow> register(@PathVariable UUID contestId,
                                      @RequestParam(required = false) String tracker) {
        if (tracker != null && !tracker.isBlank()) {
            return jdbc.query("""
                SELECT r.pos, r.tracker, r.candidate_code, COALESCE(c.label, 'Unknown'), r.status::text
                FROM register r
                LEFT JOIN candidates c ON c.contest_id = r.contest_id AND c.code = r.candidate_code
                WHERE r.contest_id = ? AND r.tracker = ?
                ORDER BY r.pos""",
                (rs, n) -> new RegisterRow(rs.getInt(1), rs.getString(2), rs.getInt(3),
                    rs.getString(4), rs.getString(5)),
                contestId, tracker.trim().toLowerCase());
        }
        return jdbc.query("""
            SELECT r.pos, r.tracker, r.candidate_code, COALESCE(c.label, 'Unknown'), r.status::text
            FROM register r
            LEFT JOIN candidates c ON c.contest_id = r.contest_id AND c.code = r.candidate_code
            WHERE r.contest_id = ?
            ORDER BY r.pos""",
            (rs, n) -> new RegisterRow(rs.getInt(1), rs.getString(2), rs.getInt(3),
                rs.getString(4), rs.getString(5)),
            contestId);
    }

    @GetMapping({"/tally/{contestId}", "/register/{contestId}/tally"})
    public TallyView tally(@PathVariable UUID contestId) {
        var meta = jdbc.query("""
            SELECT e.id, e.status::text FROM contests c JOIN elections e ON e.id = c.election_id
            WHERE c.id = ?""",
            rs -> rs.next() ? new Object[]{rs.getObject(1, UUID.class), rs.getString(2)} : null,
            contestId);
        if (meta == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Contest not found");

        List<TallyCandidate> cands = jdbc.query("""
            SELECT candidate_code, label, votes FROM tally
            WHERE contest_id = ? ORDER BY candidate_code""",
            (rs, n) -> new TallyCandidate(rs.getShort(1), rs.getString(2), rs.getLong(3)),
            contestId);

        long valid = cands.stream().mapToLong(TallyCandidate::votes).sum();
        Long invalid = jdbc.queryForObject(
            "SELECT count(*) FROM register WHERE contest_id = ? AND status = 'INVALID_CANDIDATE'",
            Long.class, contestId);
        Long dup = jdbc.queryForObject(
            "SELECT count(*) FROM register WHERE contest_id = ? AND status = 'DUPLICATE_TRACKER'",
            Long.class, contestId);

        return new TallyView(contestId, (UUID) meta[0], (String) meta[1], valid,
            invalid == null ? 0 : invalid, dup == null ? 0 : dup, cands);
    }
}
