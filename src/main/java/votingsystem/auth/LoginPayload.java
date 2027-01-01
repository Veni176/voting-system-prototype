package votingsystem.auth;

import java.nio.charset.StandardCharsets;

/**
 * The exact bytes a person signs to log in. The server builds them; it never
 * accepts a payload from the client.
 *
 * <p>The prefix separates domains, so one kind of signature can never be used
 * as another:
 * <ul>
 *   <li>{@code voting-system:login:v2} logs in a voter;</li>
 *   <li>{@code voting-system:admin-login:v1} logs in an administrator;</li>
 *   <li>{@code voting-system:ballot:v1} casts a ballot (see {@code BallotPayload}).</li>
 * </ul>
 * A voter's login signature therefore can't open an admin session, even for a
 * person who is an admin. The nonce makes every signature single-use.
 */
public final class LoginPayload {

    public static final String VOTER_PREFIX = "voting-system:login:v2";
    public static final String ADMIN_PREFIX = "voting-system:admin-login:v1";

    private LoginPayload() { }

    public static String voterText(String nonce) {
        return VOTER_PREFIX + "|" + nonce;
    }

    public static byte[] voterBytes(String nonce) {
        return voterText(nonce).getBytes(StandardCharsets.UTF_8);
    }

    public static String adminText(String nonce) {
        return ADMIN_PREFIX + "|" + nonce;
    }

    public static byte[] adminBytes(String nonce) {
        return adminText(nonce).getBytes(StandardCharsets.UTF_8);
    }
}
