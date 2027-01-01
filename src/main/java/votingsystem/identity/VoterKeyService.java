package votingsystem.identity;

import org.springframework.stereotype.Service;
import votingsystem.config.VotingProperties;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Base64;
import java.util.HexFormat;

/**
 * voter_key = HMAC-SHA256(pepper, normalized national ID), as 64 hex chars.
 *
 * <p>Why an HMAC and not a plain SHA-256: there are only ~10 billion possible
 * 10-digit numbers, so anyone with the database could hash them all and
 * reverse a plain hash in minutes. Without the secret pepper they can't.
 * The pepper lives outside the database and the repository.
 */
@Service
public class VoterKeyService {

    private final SecretKeySpec key;

    public VoterKeyService(VotingProperties props) {
        if (props.pepper() == null || props.pepper().isBlank()) {
            throw new IllegalStateException("voting.pepper is not set (env VOTING_PEPPER, base64, >= 32 bytes)");
        }
        byte[] pepper = Base64.getDecoder().decode(props.pepper());
        if (pepper.length < 32) throw new IllegalStateException("voting.pepper must be at least 32 bytes");
        this.key = new SecretKeySpec(pepper, "HmacSHA256");
    }

    /** Normalizes first, so every format of the same number gives the same key. */
    public String voterKey(String rawNationalId) {
        String id = NationalIdNormalizer.normalize(rawNationalId);
        try {
            Mac mac = Mac.getInstance("HmacSHA256");   // Mac objects aren't thread-safe: one per call
            mac.init(key);
            return HexFormat.of().formatHex(mac.doFinal(id.getBytes(StandardCharsets.US_ASCII)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
