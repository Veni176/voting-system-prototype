package votingsystem.identity;

/**
 * Login could not prove who the person is: bad signature, untrusted or revoked
 * certificate, replayed nonce, unknown provider, too low assurance, ...
 *
 * <p>The message is for logs and tests. Voters only ever see a generic
 * "login failed", so an attacker learns nothing about which check failed.
 */
public class IdentityException extends RuntimeException {
    public IdentityException(String message) { super(message); }
    public IdentityException(String message, Throwable cause) { super(message, cause); }
}
