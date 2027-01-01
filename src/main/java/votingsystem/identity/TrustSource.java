package votingsystem.identity;

import java.security.cert.X509CRL;
import java.security.cert.X509Certificate;
import java.util.List;

/**
 * Where trusted root certificates and revocation lists come from.
 * Prototype: the mock eID provider's test CA. Production: the EU trusted list
 * of qualified providers, plus their CRLs or OCSP.
 */
public interface TrustSource {
    List<X509Certificate> trustAnchors();
    List<X509CRL> crls();
}
