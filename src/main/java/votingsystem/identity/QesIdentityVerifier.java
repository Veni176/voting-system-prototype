package votingsystem.identity;

import org.bouncycastle.asn1.ASN1Primitive;
import org.bouncycastle.asn1.x500.RDN;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x500.style.BCStyle;
import org.bouncycastle.asn1.x500.style.IETFUtils;
import org.bouncycastle.asn1.x509.CertificatePolicies;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.asn1.x509.PolicyInformation;
import org.bouncycastle.cert.jcajce.JcaX509ExtensionUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import votingsystem.config.VotingProperties;
import votingsystem.crypto.Hashes;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.PublicKey;
import java.security.Signature;
import java.security.cert.CertPath;
import java.security.cert.CertPathValidator;
import java.security.cert.CertificateFactory;
import java.security.cert.PKIXParameters;
import java.security.cert.TrustAnchor;
import java.security.cert.X509CRL;
import java.security.cert.X509Certificate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Verifies a login or a ballot signed with a qualified
 * electronic signature. The steps are the ones production needs; only the
 * source of trust anchors and CRLs changes (EU trusted list instead of the
 * mock CA), which in production you'd hand to the EU DSS library.
 *
 * <ol>
 *   <li>Parse the certificate chain.</li>
 *   <li>Build a path to a trusted root (signatures, validity dates, CA flags).</li>
 *   <li>Check revocation with a current, correctly signed CRL; fail closed if none.</li>
 *   <li>Require a signing key usage on the person's certificate.</li>
 *   <li>Verify the signature over exactly the payload the server expects.</li>
 *   <li>Read the personal number and the assurance level from the certificate.</li>
 * </ol>
 */
@Component
public class QesIdentityVerifier implements IdentityVerifier {

    public static final String ISSUER_ID = "qes";

    private final ObjectProvider<TrustSource> trustSources;   // may be zero beans
    private final String qualifiedPolicyOid;

    public QesIdentityVerifier(ObjectProvider<TrustSource> trustSources, VotingProperties props) {
        this.trustSources = trustSources;
        this.qualifiedPolicyOid = props.qualifiedPolicyOid();
    }

    @Override
    public String issuerId() { return ISSUER_ID; }

    @Override
    public VerifiedIdentity verify(SignedChallenge challenge, byte[] expectedPayload) {
        if (challenge.certificateChain() == null || challenge.certificateChain().isEmpty()) {
            throw new IdentityException("No certificate");
        }
        List<X509Certificate> chain = parse(challenge.certificateChain());
        X509Certificate person = chain.get(0);
        Date now = new Date();

        X509Certificate root = validatePath(chain, now);
        checkNotRevoked(chain, root, now);
        requireSigningKeyUsage(person);
        verifySignature(person.getPublicKey(), challenge.signature(), expectedPayload);

        try {
            return new VerifiedIdentity(
                ISSUER_ID,
                personalNumber(person),
                hasPolicy(person, qualifiedPolicyOid) ? AssuranceLevel.HIGH : AssuranceLevel.LOW,
                Instant.now(),
                Hashes.sha256Hex(person.getEncoded()),
                holderName(person));
        } catch (GeneralSecurityException e) {
            throw new IdentityException("Unreadable certificate", e);
        }
    }

    // ------------------------------------------------------------------ steps

    private static List<X509Certificate> parse(List<byte[]> der) {
        try {
            CertificateFactory cf = CertificateFactory.getInstance("X.509");
            List<X509Certificate> out = new ArrayList<>();
            for (byte[] c : der) out.add((X509Certificate) cf.generateCertificate(new ByteArrayInputStream(c)));
            return out;
        } catch (GeneralSecurityException | RuntimeException e) {
            throw new IdentityException("Malformed certificate", e);
        }
    }

    /** PKIX path validation; returns the trust anchor the chain ends at. */
    private X509Certificate validatePath(List<X509Certificate> chain, Date now) {
        Set<TrustAnchor> anchors = new HashSet<>();
        trustSources.orderedStream().forEach(s ->
            s.trustAnchors().forEach(a -> anchors.add(new TrustAnchor(a, null))));
        if (anchors.isEmpty()) throw new IdentityException("No trusted eID providers configured");
        try {
            CertPath path = CertificateFactory.getInstance("X.509").generateCertPath(chain);
            PKIXParameters params = new PKIXParameters(anchors);
            params.setRevocationEnabled(false);   // done explicitly below, failing closed
            params.setDate(now);
            var result = (java.security.cert.PKIXCertPathValidatorResult)
                CertPathValidator.getInstance("PKIX").validate(path, params);
            return result.getTrustAnchor().getTrustedCert();
        } catch (GeneralSecurityException e) {
            throw new IdentityException("Certificate is not from a trusted provider or has expired", e);
        }
    }

    /** Each certificate must be covered by a current CRL from its issuer and not be on it. */
    private void checkNotRevoked(List<X509Certificate> chain, X509Certificate root, Date now) {
        List<X509CRL> crls = trustSources.orderedStream().flatMap(s -> s.crls().stream()).toList();
        for (int i = 0; i < chain.size(); i++) {
            X509Certificate cert = chain.get(i);
            X509Certificate issuer = i + 1 < chain.size() ? chain.get(i + 1) : root;
            X509CRL crl = crls.stream()
                .filter(c -> c.getIssuerX500Principal().equals(issuer.getSubjectX500Principal()))
                .filter(c -> signedBy(c, issuer.getPublicKey()))
                .filter(c -> c.getNextUpdate() != null && c.getNextUpdate().after(now))
                .findFirst()
                .orElseThrow(() -> new IdentityException("Revocation status unknown"));
            if (crl.isRevoked(cert)) throw new IdentityException("Certificate is revoked");
        }
    }

    private static boolean signedBy(X509CRL crl, PublicKey key) {
        try {
            crl.verify(key);
            return true;
        } catch (GeneralSecurityException e) {
            return false;
        }
    }

    private static void requireSigningKeyUsage(X509Certificate cert) {
        boolean[] ku = cert.getKeyUsage();   // [0] digitalSignature, [1] nonRepudiation
        if (ku == null || !(ku[0] || ku[1])) throw new IdentityException("Certificate is not for signing");
    }

    private static void verifySignature(PublicKey key, byte[] signature, byte[] payload) {
        String alg = switch (key.getAlgorithm()) {
            case "EC" -> "SHA256withECDSA";
            case "RSA" -> "SHA256withRSA";
            default -> throw new IdentityException("Unsupported key type " + key.getAlgorithm());
        };
        try {
            Signature s = Signature.getInstance(alg);
            s.initVerify(key);
            s.update(payload);
            if (signature == null || !s.verify(signature)) throw new IdentityException("Bad signature");
        } catch (GeneralSecurityException e) {
            throw new IdentityException("Bad signature", e);
        }
    }

    /** The subject's serialNumber attribute, e.g. "PNOBG-8001010001". */
    private static String personalNumber(X509Certificate cert) {
        X500Name subject = X500Name.getInstance(cert.getSubjectX500Principal().getEncoded());
        RDN[] rdns = subject.getRDNs(BCStyle.SERIALNUMBER);
        if (rdns.length != 1) throw new IdentityException("Certificate has no personal number");
        return IETFUtils.valueToString(rdns[0].getFirst().getValue());
    }

    /** The holder's name: CN, or given name + surname. Display only, never used to decide anything. */
    private static String holderName(X509Certificate cert) {
        X500Name subject = X500Name.getInstance(cert.getSubjectX500Principal().getEncoded());
        RDN[] cn = subject.getRDNs(BCStyle.CN);
        if (cn.length > 0) return IETFUtils.valueToString(cn[0].getFirst().getValue());
        RDN[] given = subject.getRDNs(BCStyle.GIVENNAME), sur = subject.getRDNs(BCStyle.SURNAME);
        String n = ((given.length > 0 ? IETFUtils.valueToString(given[0].getFirst().getValue()) : "") + " "
            + (sur.length > 0 ? IETFUtils.valueToString(sur[0].getFirst().getValue()) : "")).trim();
        return n.isEmpty() ? null : n;
    }

    private static boolean hasPolicy(X509Certificate cert, String oid) {
        byte[] ext = cert.getExtensionValue(Extension.certificatePolicies.getId());
        if (ext == null || oid == null) return false;
        try {
            ASN1Primitive value = JcaX509ExtensionUtils.parseExtensionValue(ext);
            for (PolicyInformation p : CertificatePolicies.getInstance(value).getPolicyInformation()) {
                if (p.getPolicyIdentifier().getId().equals(oid)) return true;
            }
            return false;
        } catch (IOException e) {
            throw new IdentityException("Unreadable certificate policies", e);
        }
    }
}
