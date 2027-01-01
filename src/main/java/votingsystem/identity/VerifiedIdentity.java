package votingsystem.identity;

import java.time.Instant;

/**
 * The single output every identity provider is reduced to. Nothing outside
 * the identity package needs to know what a certificate or a token is.
 *
 * @param nationalId raw, as the provider wrote it (normalize before use)
 * @param certHash   SHA-256 of the signer's certificate, for audits
 * @param name       the holder's name as the certificate states it, for display only
 */
public record VerifiedIdentity(
    String issuerId,
    String nationalId,
    AssuranceLevel level,
    Instant authenticatedAt,
    String certHash,
    String name) { }
