package votingsystem.tally;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import votingsystem.auth.VoterSession;
import votingsystem.crypto.BallotEncoding;
import votingsystem.crypto.ElGamal;
import votingsystem.crypto.ElGamalCiphertext;
import votingsystem.crypto.ElGamalGroup;
import votingsystem.crypto.ShamirSecretSharing;
import votingsystem.crypto.VerifiableShuffle;
import votingsystem.identity.IdentityVerifier;
import votingsystem.identity.SignedChallenge;
import votingsystem.identity.VerifiedIdentity;
import votingsystem.lifecycle.AuditLogService;
import votingsystem.lifecycle.ElectionLifecycleService;
import votingsystem.setup.ElectionStatus;
import votingsystem.setup.SetupExceptions;
import votingsystem.voting.BallotPayload;
import votingsystem.voting.SignatureContainer;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Mixing, threshold decryption, register publication, signature audit export,
 * and post-audit retention purge.
 */
@Service
public class TallyService {

    public record MixStageResult(UUID contestId, int stageNo, String trustee,
                                 String inputHash, String outputHash, int itemCount) { }

    public record DecryptionShareResult(UUID contestId, int trusteeIdx, String trustee, int itemCount) { }

    public record PublishResult(UUID contestId, int totalEntries, int validCount,
                                int invalidCount, int duplicateCount) { }

    public record AuditedSignatureEntry(long boardSeq, String receiptHash, String signerCertHash,
                                        String status, boolean signatureValid, Instant receivedAt) { }

    public record SignatureAuditReport(UUID contestId, int boardCount, int signedCount,
                                       boolean allVerified, List<AuditedSignatureEntry> entries) { }

    private final JdbcTemplate jdbc;
    private final ElectionLifecycleService lifecycle;
    private final AuditLogService auditLog;
    private final Map<String, IdentityVerifier> verifiers;

    public TallyService(JdbcTemplate jdbc, ElectionLifecycleService lifecycle,
                        AuditLogService auditLog, List<IdentityVerifier> verifiers) {
        this.jdbc = jdbc;
        this.lifecycle = lifecycle;
        this.auditLog = auditLog;
        this.verifiers = verifiers.stream().collect(Collectors.toMap(IdentityVerifier::issuerId, Function.identity()));
    }

    // ------------------------------------------------------------- key ceremony

    /** Saves a Shamir threshold key ceremony's public commitments and trustee shares. */
    @Transactional
    public void saveCeremony(UUID electionId, ShamirSecretSharing.KeyCeremony ceremony) {
        StringBuilder comJson = new StringBuilder("[");
        for (int i = 0; i < ceremony.commitments().size(); i++) {
            if (i > 0) comJson.append(',');
            comJson.append('"').append(ceremony.commitments().get(i).toString(16)).append('"');
        }
        comJson.append(']');

        jdbc.update("""
            INSERT INTO trustee_ceremony (election_id, threshold, total_trustees, commitments)
            VALUES (?, ?, ?, ?::jsonb)
            ON CONFLICT (election_id) DO NOTHING""",
            electionId, ceremony.threshold(), ceremony.totalTrustees(), comJson.toString());

        for (var share : ceremony.shares()) {
            jdbc.update("""
                INSERT INTO trustee_keys (election_id, trustee_idx, trustee, public_share)
                VALUES (?, ?, ?, ?)
                ON CONFLICT (election_id, trustee_idx) DO NOTHING""",
                electionId, share.index(), share.name(), share.publicShare().toString(16));
        }
        auditLog.record("TRUSTEE_CEREMONY_RECORDED", Map.of(
            "electionId", electionId.toString(),
            "threshold", ceremony.threshold(),
            "totalTrustees", ceremony.totalTrustees()));
    }

    // ------------------------------------------------------------------ mixing

    /**
     * Accepts a trustee's shuffle output + NIZK proof for {@code stageNo}, verifies
     * the input hash chain and the {@link VerifiableShuffle} proof, and stores
     * the stage and its re-encrypted items.
     */
    @Transactional
    public MixStageResult submitMixStage(UUID contestId, int stageNo, String trustee,
                                         List<ElGamalCiphertext> outputs,
                                         VerifiableShuffle.ShuffleProof proof) {
        if (stageNo < 1) throw new IllegalArgumentException("stageNo must be >= 1");
        if (trustee == null || trustee.isBlank()) throw new IllegalArgumentException("trustee name required");

        ContestCrypto ctx = loadContestCrypto(contestId);
        if (ctx.mixInputHash() == null) {
            throw new ElectionLifecycleService.InvalidState("Contest " + contestId + " is not frozen yet");
        }
        if (!ElectionStatus.MIXING.name().equals(ctx.status())) {
            throw new ElectionLifecycleService.InvalidState("Election must be MIXING (was " + ctx.status() + ")");
        }

        Integer maxStage = jdbc.queryForObject(
            "SELECT COALESCE(MAX(stage_no), 0) FROM mix_stages WHERE contest_id = ?", Integer.class, contestId);
        int expectedStage = (maxStage == null ? 0 : maxStage) + 1;
        if (stageNo != expectedStage) {
            throw new ElectionLifecycleService.InvalidState(
                "Expected mix stage " + expectedStage + " but got " + stageNo);
        }

        List<ElGamalCiphertext> inputs;
        String inputHash;
        if (stageNo == 1) {
            inputs = lifecycle.mixInputItems(contestId).stream()
                .map(it -> ElGamalCiphertext.fromBytes(it.ciphertext()).withoutProof())
                .toList();
            inputHash = ctx.mixInputHash();
        } else {
            inputs = loadStageItems(contestId, stageNo - 1);
            inputHash = jdbc.queryForObject(
                "SELECT output_hash FROM mix_stages WHERE contest_id = ? AND stage_no = ?",
                String.class, contestId, stageNo - 1);
        }

        if (!VerifiableShuffle.verify(ctx.group(), ctx.publicKey(), contestId, stageNo, inputs, outputs, proof)) {
            throw new IllegalArgumentException("Invalid verifiable shuffle proof for stage " + stageNo);
        }

        String outputHash = ElectionLifecycleService.computeStageHash(contestId, outputs);
        jdbc.update("""
            INSERT INTO mix_stages (contest_id, stage_no, trustee, input_hash, output_hash, proof)
            VALUES (?, ?, ?, ?, ?, ?)""",
            contestId, stageNo, trustee, inputHash, outputHash,
            proof.toJson().getBytes(StandardCharsets.UTF_8));

        for (int i = 0; i < outputs.size(); i++) {
            jdbc.update("""
                INSERT INTO mix_items (contest_id, stage_no, idx, ciphertext)
                VALUES (?, ?, ?, ?)""",
                contestId, stageNo, i, outputs.get(i).withoutProof().toBytes());
        }

        auditLog.record("MIX_STAGE_ADDED", Map.of(
            "electionId", ctx.electionId().toString(),
            "contestId", contestId.toString(),
            "stageNo", stageNo,
            "trustee", trustee,
            "outputHash", outputHash));
        return new MixStageResult(contestId, stageNo, trustee, inputHash, outputHash, outputs.size());
    }

    /** Runs one shuffle stage server-side on behalf of a simulated trustee. */
    @Transactional
    public MixStageResult runTrusteeShuffle(UUID contestId, String trustee) {
        ContestCrypto ctx = loadContestCrypto(contestId);
        Integer maxStage = jdbc.queryForObject(
            "SELECT COALESCE(MAX(stage_no), 0) FROM mix_stages WHERE contest_id = ?", Integer.class, contestId);
        int stageNo = (maxStage == null ? 0 : maxStage) + 1;

        List<ElGamalCiphertext> inputs = stageNo == 1
            ? lifecycle.mixInputItems(contestId).stream()
                .map(it -> ElGamalCiphertext.fromBytes(it.ciphertext()).withoutProof())
                .toList()
            : loadStageItems(contestId, stageNo - 1);

        var result = VerifiableShuffle.shuffleAndProve(ctx.group(), ctx.publicKey(), contestId, stageNo, inputs);
        return submitMixStage(contestId, stageNo, trustee, result.outputs(), result.proof());
    }

    // ---------------------------------------------------- threshold decryption

    /**
     * Verifies and records one trustee's partial decryption + Chaum-Pedersen DLEQ proofs
     * over the final mixed ciphertexts.
     */
    @Transactional
    public DecryptionShareResult submitDecryptionShare(UUID contestId,
                                                       ShamirSecretSharing.DecryptionShareProof proof) {
        ContestCrypto ctx = loadContestCrypto(contestId);
        if (!ElectionStatus.MIXING.name().equals(ctx.status())) {
            throw new ElectionLifecycleService.InvalidState("Election must be MIXING (was " + ctx.status() + ")");
        }
        List<ElGamalCiphertext> finalCts = loadFinalMixItems(contestId);

        BigInteger expectedPub = jdbc.query(
            "SELECT public_share FROM trustee_keys WHERE election_id = ? AND trustee_idx = ?",
            rs -> rs.next() ? new BigInteger(rs.getString(1), 16) : null,
            ctx.electionId(), proof.trusteeIdx());

        if (!ShamirSecretSharing.verifyDecryptionShare(ctx.group(), contestId, expectedPub, finalCts, proof)) {
            throw new IllegalArgumentException("Invalid Chaum-Pedersen DLEQ proof from trustee " + proof.trusteeIdx());
        }

        jdbc.update("""
            INSERT INTO decryption_shares (contest_id, trustee_idx, trustee, proof)
            VALUES (?, ?, ?, ?)
            ON CONFLICT (contest_id, trustee_idx) DO UPDATE
            SET trustee = EXCLUDED.trustee, proof = EXCLUDED.proof""",
            contestId, proof.trusteeIdx(), proof.trusteeName(),
            proof.toJson().getBytes(StandardCharsets.UTF_8));

        auditLog.record("DECRYPTION_SHARE_ADDED", Map.of(
            "electionId", ctx.electionId().toString(),
            "contestId", contestId.toString(),
            "trusteeIdx", proof.trusteeIdx(),
            "trustee", proof.trusteeName()));
        return new DecryptionShareResult(contestId, proof.trusteeIdx(), proof.trusteeName(), finalCts.size());
    }

    /**
     * Combines the verified decryption shares, decodes {@code (tracker, candidateCode)},
     * flags invalid candidate codes and duplicate trackers transparently, and writes
     * the public {@code register}. Transitions the election to {@code TALLIED} once all
     * its contests have published registers.
     */
    @Transactional
    public PublishResult publishRegister(UUID contestId) {
        ContestCrypto ctx = loadContestCrypto(contestId);
        if (ctx.mixInputHash() == null) {
            throw new ElectionLifecycleService.InvalidState("Contest is not frozen yet");
        }
        Long existing = jdbc.queryForObject(
            "SELECT count(*) FROM register WHERE contest_id = ?", Long.class, contestId);
        if (existing != null && existing > 0) {
            throw new ElectionLifecycleService.InvalidState("Register already published for contest " + contestId);
        }

        List<ElGamalCiphertext> finalCts = loadFinalMixItems(contestId);
        int validCount = 0, invalidCount = 0, duplicateCount = 0;

        if (!finalCts.isEmpty()) {
            Integer threshold = jdbc.query(
                "SELECT threshold FROM trustee_ceremony WHERE election_id = ?",
                rs -> rs.next() ? rs.getInt(1) : null, ctx.electionId());
            int requiredShares = threshold != null ? threshold : 1;

            List<ShamirSecretSharing.DecryptionShareProof> shares = jdbc.query("""
                SELECT proof FROM decryption_shares WHERE contest_id = ? ORDER BY trustee_idx""",
                (rs, n) -> ShamirSecretSharing.DecryptionShareProof.fromJson(
                    new String(rs.getBytes(1), StandardCharsets.UTF_8)),
                contestId);
            if (shares.size() < requiredShares) {
                throw new ElectionLifecycleService.InvalidState(
                    "Need at least " + requiredShares + " decryption shares, have " + shares.size());
            }

            List<ShamirSecretSharing.DecryptionShareProof> quorum = shares.subList(0, requiredShares);
            List<BigInteger> plaintexts = ShamirSecretSharing.combineAndDecrypt(ctx.group(), finalCts, quorum);

            Set<Integer> validCodes = new HashSet<>(jdbc.queryForList(
                "SELECT code FROM candidates WHERE contest_id = ?", Integer.class, contestId));
            Set<String> seenTrackers = new HashSet<>();

            for (int pos = 0; pos < plaintexts.size(); pos++) {
                BallotEncoding.Decoded dec = BallotEncoding.decode(ctx.group(), plaintexts.get(pos));
                String status;
                int code = dec.candidateCode();
                if (!dec.validFormat() || !validCodes.contains(code)) {
                    status = "INVALID_CANDIDATE";
                    invalidCount++;
                } else if (!seenTrackers.add(dec.tracker())) {
                    status = "DUPLICATE_TRACKER";
                    duplicateCount++;
                } else {
                    status = "VALID";
                    validCount++;
                }
                jdbc.update("""
                    INSERT INTO register (contest_id, pos, tracker, candidate_code, status)
                    VALUES (?, ?, ?, ?, ?::register_status)""",
                    contestId, pos, dec.tracker(), code, status);
            }
        }

        // Mark election TALLIED if every contest in the election is frozen and (empty or has register rows)
        Long untallied = jdbc.queryForObject("""
            SELECT count(*) FROM contests c
            WHERE c.election_id = ?
              AND (c.frozen_at IS NULL
                   OR (EXISTS (SELECT 1 FROM mix_items m WHERE m.contest_id = c.id)
                       AND NOT EXISTS (SELECT 1 FROM register r WHERE r.contest_id = c.id)))""",
            Long.class, ctx.electionId());
        if (untallied != null && untallied == 0) {
            jdbc.update("""
                UPDATE elections SET status = 'TALLIED'::election_status
                WHERE id = ? AND status = 'MIXING'::election_status""", ctx.electionId());
        }

        auditLog.record("REGISTER_PUBLISHED", Map.of(
            "electionId", ctx.electionId().toString(),
            "contestId", contestId.toString(),
            "totalEntries", finalCts.size(),
            "validCount", validCount,
            "invalidCount", invalidCount,
            "duplicateCount", duplicateCount));
        return new PublishResult(contestId, finalCts.size(), validCount, invalidCount, duplicateCount);
    }

    // --------------------------------------------------- signature audit & purge

    /**
     * Re-verifies every stored outer-envelope eID signature in {@code signed_ballots}
     * against the corresponding {@code bulletin_board} entry and cast nonce, so
     * independent auditors can confirm no ballot was injected by a dishonest server.
     */
    @Transactional(readOnly = true)
    public SignatureAuditReport auditSignedBallots(UUID contestId) {
        UUID electionId = jdbc.query(
            "SELECT election_id FROM contests WHERE id = ?",
            rs -> rs.next() ? rs.getObject(1, UUID.class) : null, contestId);
        if (electionId == null) throw new SetupExceptions.NotFound("contest", contestId);

        Long boardCount = jdbc.queryForObject(
            "SELECT count(*) FROM bulletin_board WHERE contest_id = ?", Long.class, contestId);
        IdentityVerifier qes = verifiers.get("qes");

        List<AuditedSignatureEntry> entries = jdbc.query("""
            SELECT b.seq, b.receipt_hash, sb.signature, sb.signer_cert_hash, sb.status::text, sb.received_at,
                   -- Stored with the ballot since V3; the nonces-table lookup only
                   -- covers ballots cast before V3 whose session hasn't been purged yet.
                   COALESCE(sb.cast_nonce,
                       (SELECT n.nonce FROM nonces n
                        WHERE n.contest_id = b.contest_id
                          AND n.ciphertext_hash = b.receipt_hash
                          AND n.purpose = 'CAST'
                          AND n.used_at IS NOT NULL
                        ORDER BY n.used_at DESC LIMIT 1)) AS cast_nonce
            FROM bulletin_board b
            LEFT JOIN signed_ballots sb ON sb.contest_id = b.contest_id AND sb.board_seq = b.seq
            WHERE b.contest_id = ?
            ORDER BY b.seq""",
            (rs, n) -> {
                long seq = rs.getLong("seq");
                String receipt = rs.getString("receipt_hash");
                byte[] sigBytes = rs.getBytes("signature");
                String certHash = rs.getString("signer_cert_hash");
                String status = rs.getString("status");
                var ts = rs.getTimestamp("received_at");
                String castNonce = rs.getString("cast_nonce");
                boolean valid = false;
                if (qes != null && sigBytes != null && castNonce != null) {
                    try {
                        SignedChallenge sc = SignatureContainer.decode(sigBytes);
                        VerifiedIdentity vid = qes.verify(sc, BallotPayload.bytes(electionId, contestId, castNonce, receipt));
                        valid = certHash != null && certHash.equals(vid.certHash());
                    } catch (RuntimeException ignored) {
                        valid = false;
                    }
                }
                return new AuditedSignatureEntry(seq, receipt, certHash, status, valid,
                    ts == null ? null : ts.toInstant());
            },
            contestId);

        int bCount = boardCount == null ? 0 : boardCount.intValue();
        boolean allOk = entries.size() == bCount && entries.stream().allMatch(AuditedSignatureEntry::signatureValid);
        return new SignatureAuditReport(contestId, bCount, entries.size(), allOk, entries);
    }

    /**
     * Post-audit retention purge: deletes the {@code voter_key}-to-{@code board_seq}
     * link in {@code signed_ballots} once the election is {@code TALLIED}.
     */
    @Transactional
    public int purgeVoterLinks(UUID contestId) {
        ContestCrypto ctx = loadContestCrypto(contestId);
        if (!ElectionStatus.TALLIED.name().equals(ctx.status())) {
            throw new ElectionLifecycleService.InvalidState(
                "Retention purge is only allowed once election is TALLIED (was " + ctx.status() + ")");
        }
        int deleted = jdbc.update("DELETE FROM signed_ballots WHERE contest_id = ?", contestId);
        auditLog.record("RETENTION_PURGE", Map.of(
            "electionId", ctx.electionId().toString(),
            "contestId", contestId.toString(),
            "purgedSignedBallots", deleted));
        return deleted;
    }

    // ---------------------------------------------------------------- internals

    public List<ElGamalCiphertext> loadFinalMixItems(UUID contestId) {
        Integer maxStage = jdbc.queryForObject(
            "SELECT MAX(stage_no) FROM mix_stages WHERE contest_id = ?", Integer.class, contestId);
        if (maxStage == null) {
            // 0-ballot contest can be tallied without mix stages; non-empty contests require >= 1 stage.
            List<ElectionLifecycleService.MixInputItem> input = lifecycle.mixInputItems(contestId);
            if (input.isEmpty()) return List.of();
            throw new ElectionLifecycleService.InvalidState("Contest " + contestId + " has no mix stages yet");
        }
        return loadStageItems(contestId, maxStage);
    }

    private List<ElGamalCiphertext> loadStageItems(UUID contestId, int stageNo) {
        return jdbc.query("""
            SELECT ciphertext FROM mix_items
            WHERE contest_id = ? AND stage_no = ?
            ORDER BY idx""",
            (rs, n) -> ElGamalCiphertext.fromBytes(rs.getBytes(1)).withoutProof(),
            contestId, stageNo);
    }

    private record ContestCrypto(UUID electionId, String status, String mixInputHash,
                                 ElGamalGroup group, BigInteger publicKey) { }

    private ContestCrypto loadContestCrypto(UUID contestId) {
        var row = jdbc.query("""
            SELECT e.id AS eid, e.status::text AS status, c.mix_input_hash,
                   e.group_params::text AS gp, e.public_key AS pk
            FROM contests c JOIN elections e ON e.id = c.election_id
            WHERE c.id = ?""",
            rs -> {
                if (!rs.next()) return null;
                Map<String, Object> m = new HashMap<>();
                m.put("eid", rs.getObject("eid", UUID.class));
                m.put("status", rs.getString("status"));
                m.put("mixHash", rs.getString("mix_input_hash"));
                m.put("gp", rs.getString("gp"));
                m.put("pk", rs.getString("pk"));
                return m;
            },
            contestId);
        if (row == null) throw new SetupExceptions.NotFound("contest", contestId);
        String gpJson = (String) row.get("gp");
        if (!ElGamalGroup.isConfigured(gpJson)) {
            throw new ElectionLifecycleService.InvalidState("Election has no ElGamal group configured");
        }
        ElGamalGroup group = ElGamalGroup.fromJson(gpJson);
        BigInteger pk = ElGamal.parsePublicKey(group, (String) row.get("pk"));
        return new ContestCrypto(
            (UUID) row.get("eid"),
            (String) row.get("status"),
            (String) row.get("mixHash"),
            group, pk);
    }
}
