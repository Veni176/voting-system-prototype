package votingsystem.tally;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import votingsystem.crypto.ElGamalCiphertext;
import votingsystem.crypto.ElGamalGroup;
import votingsystem.crypto.ShamirSecretSharing;
import votingsystem.lifecycle.ElectionLifecycleService;

import votingsystem.config.PepperSeal;
import votingsystem.config.VotingProperties;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Store of simulated trustee Shamir shares for prototype/demo elections.
 *
 * <p>The secret shares are kept in {@code trustee_secret_shares}, sealed with
 * AES-256-GCM under a key derived from the pepper, so an election can be
 * counted automatically when it closes, even after a restart. Whoever holds
 * both the database and the pepper can therefore decrypt ballots: this is the
 * prototype's stand-in for trustees and must not be how a real election runs.
 *
 * <p>In production, trustees run {@link TrusteeCli} offline on separate machines
 * and submit stages/shares to {@code /trustee/...} endpoints; the server never
 * holds any secret share.
 */
@Component
public class SimulatedTrusteeStore {


    private final Map<UUID, ShamirSecretSharing.KeyCeremony> ceremonies = new ConcurrentHashMap<>();
    private final JdbcTemplate jdbc;
    private final ElectionLifecycleService lifecycle;
    private final TallyService tally;
    private final PepperSeal sealer;

    public SimulatedTrusteeStore(JdbcTemplate jdbc, ElectionLifecycleService lifecycle, TallyService tally,
                                 VotingProperties props) {
        this.jdbc = jdbc;
        this.lifecycle = lifecycle;
        this.tally = tally;
        this.sealer = new PepperSeal(props.pepper(), "voting-system:trustee-share-seal:v1");
    }

    /** Keeps the ceremony and saves its secret shares, sealed. Call after {@code TallyService.saveCeremony}. */
    public void store(UUID electionId, ShamirSecretSharing.KeyCeremony ceremony) {
        ceremonies.put(electionId, ceremony);
        for (var share : ceremony.shares()) {
            jdbc.update("""
                INSERT INTO trustee_secret_shares (election_id, trustee_idx, sealed) VALUES (?, ?, ?)
                ON CONFLICT DO NOTHING""",
                electionId, share.index(), seal(electionId, share.index(), share.secretShare().toString(16)));
        }
    }

    /** The ceremony, from memory or rebuilt from the database; null if its shares were never saved. */
    public ShamirSecretSharing.KeyCeremony get(UUID electionId) {
        return ceremonies.computeIfAbsent(electionId, this::load);
    }

    private ShamirSecretSharing.KeyCeremony load(UUID electionId) {
        Map<Integer, String> sealedShares = new java.util.HashMap<>();
        jdbc.query("SELECT trustee_idx, sealed FROM trustee_secret_shares WHERE election_id = ?",
            (org.springframework.jdbc.core.RowCallbackHandler) rs -> sealedShares.put(rs.getInt(1),
                open(electionId, rs.getInt(1), rs.getBytes(2))), electionId);
        if (sealedShares.isEmpty()) return null;
        var head = jdbc.queryForMap("""
            SELECT e.public_key, t.threshold, t.total_trustees, t.commitments::text AS commitments
            FROM elections e JOIN trustee_ceremony t ON t.election_id = e.id WHERE e.id = ?""", electionId);
        List<ShamirSecretSharing.TrusteeShare> shares = new ArrayList<>();
        jdbc.query("SELECT trustee_idx, trustee, public_share FROM trustee_keys WHERE election_id = ? ORDER BY trustee_idx",
            (org.springframework.jdbc.core.RowCallbackHandler) rs -> {
                String secret = sealedShares.get(rs.getInt(1));
                if (secret != null) shares.add(new ShamirSecretSharing.TrusteeShare(rs.getInt(1), rs.getString(2),
                    new BigInteger(secret, 16), new BigInteger(rs.getString(3), 16)));
            }, electionId);
        List<BigInteger> commitments = new ArrayList<>();
        for (String c : ((String) head.get("commitments")).replaceAll("[\\[\\]\"\\s]", "").split(",")) {
            if (!c.isEmpty()) commitments.add(new BigInteger(c, 16));
        }
        return new ShamirSecretSharing.KeyCeremony(new BigInteger((String) head.get("public_key"), 16),
            ((Number) head.get("threshold")).intValue(), ((Number) head.get("total_trustees")).intValue(),
            shares, commitments);
    }

    // ------------------------------------------------------------------ sealing

    /** The election and trustee are bound in as AAD. */
    private byte[] seal(UUID electionId, int idx, String secretHex) {
        return sealer.seal(secretHex.getBytes(StandardCharsets.UTF_8), electionId + "|" + idx);
    }

    private String open(UUID electionId, int idx, byte[] sealed) {
        return new String(sealer.open(sealed, electionId + "|" + idx), StandardCharsets.UTF_8);
    }

    /**
     * Convenience flow for prototype demos: freezes the contest (if not already frozen),
     * runs 3 verifiable shuffle stages (trustee-1..3), computes threshold decryption shares
     * with the required quorum, and publishes the public register.
     */
    public TallyService.PublishResult simulateFullTally(UUID contestId) {
        var row = jdbc.queryForMap("""
            SELECT c.election_id, c.frozen_at, e.group_params::text AS gp
            FROM contests c JOIN elections e ON e.id = c.election_id
            WHERE c.id = ?""", contestId);
        UUID electionId = (UUID) row.get("election_id");
        if (row.get("frozen_at") == null) {
            lifecycle.freezeContest(contestId);
        }
        ShamirSecretSharing.KeyCeremony ceremony = get(electionId);
        if (ceremony == null) {
            throw new ElectionLifecycleService.InvalidState(
                "No simulated trustee shares stored for election " + electionId);
        }

        List<ElectionLifecycleService.MixInputItem> input = lifecycle.mixInputItems(contestId);
        if (!input.isEmpty()) {
            Integer currentStage = jdbc.queryForObject(
                "SELECT COALESCE(MAX(stage_no), 0) FROM mix_stages WHERE contest_id = ?", Integer.class, contestId);
            if (currentStage == null || currentStage == 0) {
                for (var share : ceremony.shares()) {
                    tally.runTrusteeShuffle(contestId, share.name());
                }
            }
            ElGamalGroup group = ElGamalGroup.fromJson((String) row.get("gp"));
            List<ElGamalCiphertext> finalCts = tally.loadFinalMixItems(contestId);
            for (int i = 0; i < ceremony.threshold(); i++) {
                var share = ceremony.shares().get(i);
                var proof = ShamirSecretSharing.partialDecrypt(group, contestId, share, finalCts);
                tally.submitDecryptionShare(contestId, proof);
            }
        }
        return tally.publishRegister(contestId);
    }
}
