package votingsystem.auth;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import votingsystem.config.VotingProperties;
import votingsystem.identity.IdentityException;

import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Base64;

/**
 * Single-use random challenges. A nonce makes every signature fresh: a
 * signature captured from an earlier login can't be replayed, because its
 * nonce is already used.
 */
@Service
public class NonceService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final JdbcTemplate jdbc;
    private final VotingProperties props;

    public NonceService(JdbcTemplate jdbc, VotingProperties props) {
        this.jdbc = jdbc;
        this.props = props;
    }

    public record Issued(String nonce, Instant expiresAt) { }

    /** 32 random bytes as base64url without padding: always 43 characters. */
    public Issued issueLogin() {
        String nonce = randomNonce();
        Instant expires = Instant.now().plus(props.loginNonceTtl());
        jdbc.update("INSERT INTO nonces (nonce, purpose, expires_at) VALUES (?, 'LOGIN', ?)",
            nonce, Timestamp.from(expires));
        return new Issued(nonce, expires);
    }

    /**
     * A nonce for casting, bound at birth to one session, one contest and one
     * exact ciphertext (by its hash). The signature over it is therefore only
     * good for that ballot, by that voter, in that contest.
     */
    public Issued issueCast(java.util.UUID sessionId, java.util.UUID contestId, String ciphertextHash) {
        String nonce = randomNonce();
        Instant expires = Instant.now().plus(props.loginNonceTtl());
        jdbc.update("""
            INSERT INTO nonces (nonce, purpose, session_id, contest_id, ciphertext_hash, expires_at)
            VALUES (?, 'CAST', ?, ?, ?, ?)""", nonce, sessionId, contestId, ciphertextHash, Timestamp.from(expires));
        return new Issued(nonce, expires);
    }

    /** Consumes a CAST nonce only if every binding matches; otherwise nothing changes. */
    public void consumeCast(String nonce, java.util.UUID sessionId, java.util.UUID contestId, String ciphertextHash) {
        int updated = jdbc.update("""
            UPDATE nonces SET used_at = now()
            WHERE nonce = ? AND purpose = 'CAST' AND session_id = ? AND contest_id = ?
              AND ciphertext_hash = ? AND used_at IS NULL AND expires_at > now()""",
            nonce, sessionId, contestId, ciphertextHash);
        if (updated != 1) throw new IdentityException("Cast nonce unknown, expired, used, or for another ballot");
    }

    private static String randomNonce() {
        byte[] b = new byte[32];
        RANDOM.nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    /**
     * Marks the nonce used. One atomic statement: of two parallel requests with
     * the same nonce, exactly one updates a row; the other gets 0 and fails.
     */
    public void consumeLogin(String nonce) {
        int updated = jdbc.update("""
            UPDATE nonces SET used_at = now()
            WHERE nonce = ? AND purpose = 'LOGIN' AND used_at IS NULL AND expires_at > now()""",
            nonce);
        if (updated != 1) throw new IdentityException("Unknown, expired or already used challenge");
    }
}
