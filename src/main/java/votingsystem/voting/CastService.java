package votingsystem.voting;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import votingsystem.auth.NonceService;
import votingsystem.auth.VoterSession;
import votingsystem.board.BoardHash;
import votingsystem.board.BoardService;
import votingsystem.config.VotingProperties;
import votingsystem.crypto.ElGamalCiphertext;
import votingsystem.crypto.ElGamalGroup;
import votingsystem.identity.IdentityException;
import votingsystem.identity.IdentityVerifier;
import votingsystem.identity.NationalIdNormalizer;
import votingsystem.identity.SignedChallenge;
import votingsystem.identity.VerifiedIdentity;
import votingsystem.identity.VoterKeyService;
import votingsystem.registry.Eligibility;
import votingsystem.registry.EligibilityRegistry;
import votingsystem.setup.ElectionWindow;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Prepare and cast. The cast is the heart of the system: one database
 * transaction that either stores the ballot completely (board entry +
 * signed envelope) or not at all.
 */
@Service
public class CastService {

    /** Upper bound for one encrypted ballot; real ElGamal ballots are far smaller. */
    static final int MAX_CIPHERTEXT_BYTES = 16 * 1024;

    private final ElectionWindow window;
    private final BallotService ballots;
    private final NonceService nonces;
    private final Map<String, IdentityVerifier> verifiers;
    private final VoterKeyService keys;
    private final EligibilityRegistry registry;
    private final BoardService board;
    private final JdbcTemplate jdbc;
    private final VotingProperties props;

    public CastService(ElectionWindow window, BallotService ballots, NonceService nonces,
                       List<IdentityVerifier> verifiers, VoterKeyService keys, EligibilityRegistry registry,
                       BoardService board, JdbcTemplate jdbc, VotingProperties props) {
        this.window = window;
        this.ballots = ballots;
        this.nonces = nonces;
        this.verifiers = verifiers.stream().collect(Collectors.toMap(IdentityVerifier::issuerId, Function.identity()));
        this.keys = keys;
        this.registry = registry;
        this.board = board;
        this.jdbc = jdbc;
        this.props = props;
    }

    public record Prepared(String nonce, String payload, Instant expiresAt) { }

    /** What the voter keeps: proof their ballot is on the board, revealing nothing about the choice. */
    public record Receipt(UUID contestId, long seq, String receiptHash, String entryHash) { }

    public record ContestStatus(UUID contestId, boolean voted) { }

    // ----------------------------------------------------------------- prepare

    /**
     * Step 1 of casting: the browser has encrypted the ballot and sends only
     * its hash. It gets back a nonce bound to (session, contest, hash) and the
     * exact text the eID must sign.
     */
    public Prepared prepare(VoterSession s, UUID contestId, String ciphertextHash) {
        UUID electionId = ballots.requireOnBallot(s, contestId);
        window.requireOpen(electionId);
        if (ciphertextHash == null || !ciphertextHash.matches("[0-9a-f]{64}")) {
            throw new VotingExceptions.BallotRejected("Malformed ciphertext hash");
        }
        if (hasVoted(contestId, s.voterKey())) throw new VotingExceptions.AlreadyVoted();
        NonceService.Issued n = nonces.issueCast(s.id(), contestId, ciphertextHash);
        return new Prepared(n.nonce(),
            BallotPayload.text(electionId, contestId, n.nonce(), ciphertextHash), n.expiresAt());
    }

    // -------------------------------------------------------------------- cast

    /**
     * Step 2: store the signed, encrypted ballot.
     *
     * <ol>
     *   <li>Cheap input checks, election open, contest on this voter's ballot.</li>
     *   <li>Consume the nonce, which only works for this session, contest and
     *       exact ciphertext.</li>
     *   <li>Verify the eID signature over the ballot payload.</li>
     *   <li>The signer must be the logged-in voter, still eligible, still in
     *       the same district.</li>
     *   <li>Append to the board, then insert the signed envelope. The unique
     *       constraint on (contest, voter_key) is the final word on "once":
     *       if it fires, the whole transaction (board entry included) rolls back.</li>
     * </ol>
     */
    @Transactional
    public Receipt cast(VoterSession s, UUID contestId, String issuer, byte[] ciphertext,
                        String nonce, SignedChallenge signed) {
        if (ciphertext == null || ciphertext.length == 0 || ciphertext.length > MAX_CIPHERTEXT_BYTES) {
            throw new VotingExceptions.BallotRejected("Ciphertext missing or too large");
        }
        UUID electionId = ballots.requireOnBallot(s, contestId);
        ElectionWindow.OpenElection election = window.requireOpen(electionId);

        String ctHash = BoardHash.receipt(ciphertext);
        VerifiedIdentity signer;
        try {
            nonces.consumeCast(nonce, s.id(), contestId, ctHash);
            IdentityVerifier verifier = verifiers.get(issuer);
            if (verifier == null) throw new IdentityException("Unknown identity provider");
            signer = verifier.verify(signed, BallotPayload.bytes(electionId, contestId, nonce, ctHash));
        } catch (IdentityException e) {
            throw new VotingExceptions.BallotRejected(e.getMessage(), e);
        }
        if (signer.level().compareTo(props.minimumAssurance()) < 0) {
            throw new VotingExceptions.BallotRejected("Assurance level too low");
        }

        String nationalId = NationalIdNormalizer.normalize(signer.nationalId());
        String voterKey = keys.voterKey(nationalId);
        if (!voterKey.equals(s.voterKey())) {
            throw new VotingExceptions.BallotRejected("Signer is not the logged-in voter");
        }
        Eligibility e = registry.check(nationalId, election.electionDay());
        if (!e.eligible()) throw new VotingExceptions.RegisterChanged("No longer eligible: " + e.status());
        if (!e.districtId().equals(s.districtId())) {
            throw new VotingExceptions.RegisterChanged("District changed since login");
        }

        // When the election uses real ElGamal parameters, require a valid ciphertext
        // and Schnorr plaintext-knowledge proof bound to this contest (stops ballot copying).
        String groupParamsJson = jdbc.queryForObject(
            "SELECT group_params::text FROM elections WHERE id = ?", String.class, electionId);
        if (ElGamalGroup.isConfigured(groupParamsJson)) {
            try {
                ElGamalGroup group = ElGamalGroup.fromJson(groupParamsJson);
                ElGamalCiphertext parsed = ElGamalCiphertext.fromBytes(ciphertext);
                if (!parsed.verifyWithPok(group, contestId)) {
                    throw new VotingExceptions.BallotRejected("Invalid plaintext-knowledge proof");
                }
            } catch (IllegalArgumentException ex) {
                throw new VotingExceptions.BallotRejected("Malformed ElGamal ciphertext", ex);
            }
        }

        // Friendly early answer; the constraint below is what actually guarantees it.
        if (hasVoted(contestId, voterKey)) throw new VotingExceptions.AlreadyVoted();

        BoardService.Entry entry;
        try {
            entry = board.append(contestId, ciphertext);
        } catch (BoardService.DuplicateCiphertext dup) {
            throw new VotingExceptions.BallotRejected("Duplicate ciphertext");
        }
        try {
            jdbc.update("""
                INSERT INTO signed_ballots (contest_id, voter_key, board_seq, signature, signer_cert_hash, cast_nonce)
                VALUES (?, ?, ?, ?, ?, ?)""",
                // The nonce is part of the signed payload, so auditors need it later;
                // the nonces table row itself is short-lived (deleted with the session).
                contestId, voterKey, entry.seq(), SignatureContainer.encode(signed), signer.certHash(), nonce);
        } catch (DuplicateKeyException dup) {
            if (String.valueOf(dup.getMessage()).contains("one_vote_per_voter")) throw new VotingExceptions.AlreadyVoted();
            throw dup;
        }
        return new Receipt(contestId, entry.seq(), entry.receiptHash(), entry.entryHash());
    }

    // ------------------------------------------------------------------ status

    /** For each contest on the voter's ballot: has this voter voted yet? Only their own state. */
    public List<ContestStatus> status(VoterSession s) {
        Set<UUID> voted = Set.copyOf(jdbc.queryForList(
            "SELECT contest_id FROM signed_ballots WHERE voter_key = ?", UUID.class, s.voterKey()));
        return ballots.ballotFor(s).elections().stream()
            .flatMap(e -> e.contests().stream())
            .map(c -> new ContestStatus(c.id(), voted.contains(c.id())))
            .toList();
    }

    private boolean hasVoted(UUID contestId, String voterKey) {
        Long n = jdbc.queryForObject(
            "SELECT count(*) FROM signed_ballots WHERE contest_id = ? AND voter_key = ?", Long.class, contestId, voterKey);
        return n != null && n > 0;
    }
}
