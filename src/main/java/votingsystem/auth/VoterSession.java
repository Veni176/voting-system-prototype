package votingsystem.auth;

import java.time.Instant;
import java.util.UUID;

/**
 * A logged-in voter, as the rest of the app sees them. It holds the HMAC voter
 * key and the district from the register, and deliberately never the national
 * ID, so no code after login can leak it.
 *
 * <p>A session isn't tied to one election: the voter logs in once and sees
 * every election running in their district. {@code displayName} is the name from
 * the eID certificate, shown on the page; nothing is decided by it.
 */
public record VoterSession(UUID id, String voterKey, String districtId, Instant expiresAt, String displayName) {

    /** A session without a display name (tests, or a certificate that states none). */
    public VoterSession(UUID id, String voterKey, String districtId, Instant expiresAt) {
        this(id, voterKey, districtId, expiresAt, null);
    }
}
