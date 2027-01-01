package votingsystem.auth;

import org.springframework.stereotype.Component;
import votingsystem.config.VotingProperties;
import votingsystem.identity.IdentityException;
import votingsystem.identity.IdentityVerifier;
import votingsystem.identity.NationalIdNormalizer;
import votingsystem.identity.SignedChallenge;
import votingsystem.identity.VerifiedIdentity;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The eID part of both logins (voter and admin): burn the challenge, check the
 * signature over the given payload, check the assurance level, and return the
 * normalized personal number. What the caller does with that number (register
 * lookup, admin list lookup) is up to it.
 */
@Component
public class EidAuthenticator {

    private final Map<String, IdentityVerifier> verifiers;
    private final NonceService nonces;
    private final VotingProperties props;

    public EidAuthenticator(List<IdentityVerifier> verifiers, NonceService nonces, VotingProperties props) {
        this.verifiers = verifiers.stream().collect(Collectors.toMap(IdentityVerifier::issuerId, Function.identity()));
        this.nonces = nonces;
        this.props = props;
    }

    public NonceService.Issued challenge() {
        return nonces.issueLogin();
    }

    /** Who signed: the normalized 10-digit personal number, and the name from the certificate. */
    public record Signer(String nationalId, String name) { }

    public Signer authenticate(String issuer, String nonce, byte[] payload, SignedChallenge signed) {
        IdentityVerifier verifier = verifiers.get(issuer);
        if (verifier == null) throw new IdentityException("Unknown identity provider");
        // Burn the nonce before checking the signature: a failed attempt can't be retried with it.
        nonces.consumeLogin(nonce);
        VerifiedIdentity id = verifier.verify(signed, payload);
        if (id.level().compareTo(props.minimumAssurance()) < 0) {
            throw new IdentityException("Assurance level too low: " + id.level());
        }
        String name = id.name() == null ? null : id.name().strip();
        if (name != null && name.length() > 200) name = name.substring(0, 200);
        return new Signer(NationalIdNormalizer.normalize(id.nationalId()), name);
    }
}
