package votingsystem.voting;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * The exact text a voter signs to cast a ballot (the "outer envelope").
 *
 * <pre>voting-system:ballot:v1|&lt;electionId&gt;|&lt;contestId&gt;|&lt;nonce&gt;|&lt;ciphertextHash&gt;</pre>
 *
 * The prefix differs from the login one, so a login signature can never be
 * used as a ballot signature. The contest id stops a ballot being redirected
 * to another race; the ciphertext hash ties the signature to this exact
 * encrypted ballot, so changing one byte breaks it.
 */
public final class BallotPayload {
    public static final String PREFIX = "voting-system:ballot:v1";

    private BallotPayload() { }

    public static String text(UUID electionId, UUID contestId, String nonce, String ciphertextHash) {
        return PREFIX + "|" + electionId + "|" + contestId + "|" + nonce + "|" + ciphertextHash;
    }

    public static byte[] bytes(UUID electionId, UUID contestId, String nonce, String ciphertextHash) {
        return text(electionId, contestId, nonce, ciphertextHash).getBytes(StandardCharsets.UTF_8);
    }
}
