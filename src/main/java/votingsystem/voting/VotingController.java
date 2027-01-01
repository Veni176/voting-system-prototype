package votingsystem.voting;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import votingsystem.auth.VoterSession;
import votingsystem.identity.SignedChallenge;

import java.util.Base64;
import java.util.List;
import java.util.UUID;

/**
 * Voter endpoints. Each method takes a {@link VoterSession}, so each one
 * requires a valid session cookie (401 otherwise).
 *
 * <pre>
 * GET  /api/ballot                                  -> key, group, contests of MY district
 * POST /api/vote/prepare {contestId, ciphertextHash} -> {nonce, payload, expiresAt}
 *      (the eID signs "payload")
 * POST /api/vote/cast {contestId, issuer, ciphertext, nonce, signature, certificateChain}
 *                                                    -> receipt {contestId, seq, receiptHash, entryHash}
 * GET  /api/vote/status                             -> [{contestId, voted}]
 * </pre>
 */
@RestController
@RequestMapping("/api")
public class VotingController {

    private final BallotService ballots;
    private final CastService casting;

    public VotingController(BallotService ballots, CastService casting) {
        this.ballots = ballots;
        this.casting = casting;
    }

    public record PrepareRequest(UUID contestId, String ciphertextHash) { }

    /** ciphertext, signature and certificates are standard base64. */
    public record CastRequest(UUID contestId, String issuer, String ciphertext, String nonce,
                              String signature, List<String> certificateChain) { }

    @GetMapping("/ballot")
    public BallotService.Ballot ballot(VoterSession session) {
        return ballots.ballotFor(session);
    }

    @PostMapping("/vote/prepare")
    public CastService.Prepared prepare(VoterSession session, @RequestBody PrepareRequest req) {
        return casting.prepare(session, req.contestId(), req.ciphertextHash());
    }

    @PostMapping("/vote/cast")
    public CastService.Receipt cast(VoterSession session, @RequestBody CastRequest req) {
        SignedChallenge signed = new SignedChallenge(
            decode(req.signature()),
            req.certificateChain() == null ? List.of() : req.certificateChain().stream().map(VotingController::decode).toList());
        return casting.cast(session, req.contestId(), req.issuer(), decode(req.ciphertext()), req.nonce(), signed);
    }

    @GetMapping("/vote/status")
    public List<CastService.ContestStatus> status(VoterSession session) {
        return casting.status(session);
    }

    private static byte[] decode(String base64) {
        if (base64 == null) return null;
        try {
            return Base64.getDecoder().decode(base64);
        } catch (IllegalArgumentException e) {
            throw new VotingExceptions.BallotRejected("Malformed base64", e);
        }
    }
}
