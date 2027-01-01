package votingsystem.identity;

/**
 * One way of proving identity (qualified signature today; a bank's OIDC login
 * or the EU digital identity wallet could be added as more implementations).
 */
public interface IdentityVerifier {

    /** Short id the client names when logging in, e.g. "qes". */
    String issuerId();

    /**
     * Checks that {@code challenge} is a valid signature over exactly
     * {@code expectedPayload} by a trusted, unrevoked person certificate.
     *
     * @throws IdentityException if anything doesn't check out
     */
    VerifiedIdentity verify(SignedChallenge challenge, byte[] expectedPayload);
}
