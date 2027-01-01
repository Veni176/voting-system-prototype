package votingsystem.mockeid;

import org.bouncycastle.asn1.ASN1ObjectIdentifier;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x500.X500NameBuilder;
import org.bouncycastle.asn1.x500.style.BCStyle;
import org.bouncycastle.asn1.x509.BasicConstraints;
import org.bouncycastle.asn1.x509.CRLReason;
import org.bouncycastle.asn1.x509.CertificatePolicies;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.asn1.x509.KeyUsage;
import org.bouncycastle.asn1.x509.PolicyInformation;
import org.bouncycastle.cert.X509v2CRLBuilder;
import org.bouncycastle.cert.X509v3CertificateBuilder;
import org.bouncycastle.cert.jcajce.JcaX509CRLConverter;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.operator.ContentSigner;
import org.bouncycastle.operator.OperatorCreationException;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;

import java.math.BigInteger;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.security.cert.X509CRL;
import java.security.cert.X509Certificate;
import java.security.spec.ECGenParameterSpec;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A tiny certificate authority, standing in for a qualified trust service
 * provider (Evrotrust, B-Trust, ...). It issues certificates shaped like real
 * qualified ones, so the verifier code is the same one production would use:
 *
 * <ul>
 *   <li>subject {@code SERIALNUMBER=PNOBG-<EGN>} (ETSI EN 319 412-1 form)</li>
 *   <li>key usage digitalSignature + nonRepudiation</li>
 *   <li>optionally the "qualified" certificate policy OID</li>
 * </ul>
 *
 * Keys and certificates live in memory; {@link #restore} rebuilds an
 * authority from a saved key and certificate (the mock eID keeps its root
 * across restarts that way). Revocations are not saved.
 */
public class TestCertificateAuthority {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final KeyPair caKeys;
    private final X509Certificate caCert;
    private final X500Name caName;
    /** Revoked certificate serial numbers and when they were revoked. */
    private final Map<BigInteger, Instant> revoked = new ConcurrentHashMap<>();

    public TestCertificateAuthority(String commonName) {
        try {
            this.caKeys = newEcKeyPair();
            this.caName = new X500NameBuilder(BCStyle.INSTANCE)
                .addRDN(BCStyle.C, "BG")
                .addRDN(BCStyle.O, "voting-system test")
                .addRDN(BCStyle.CN, commonName)
                .build();
            Instant now = Instant.now();
            X509v3CertificateBuilder b = new JcaX509v3CertificateBuilder(
                caName, serial(), Date.from(now.minus(Duration.ofMinutes(5))),
                Date.from(now.plus(Duration.ofDays(3650))), caName, caKeys.getPublic());
            b.addExtension(Extension.basicConstraints, true, new BasicConstraints(true));
            b.addExtension(Extension.keyUsage, true, new KeyUsage(KeyUsage.keyCertSign | KeyUsage.cRLSign));
            this.caCert = toCert(b, caKeys);
        } catch (Exception e) {
            throw new IllegalStateException("Could not create test CA", e);
        }
    }

    private TestCertificateAuthority(KeyPair keys, X509Certificate cert) {
        this.caKeys = keys;
        this.caCert = cert;
        // The issuer name in new certificates must match the root's subject byte for byte.
        this.caName = X500Name.getInstance(cert.getSubjectX500Principal().getEncoded());
    }

    /** An authority from a saved PKCS#8 private key and DER certificate. */
    public static TestCertificateAuthority restore(byte[] pkcs8Key, byte[] certDer) {
        try {
            X509Certificate cert = (X509Certificate) java.security.cert.CertificateFactory.getInstance("X.509")
                .generateCertificate(new java.io.ByteArrayInputStream(certDer));
            java.security.PrivateKey key = java.security.KeyFactory.getInstance("EC")
                .generatePrivate(new java.security.spec.PKCS8EncodedKeySpec(pkcs8Key));
            return new TestCertificateAuthority(new KeyPair(cert.getPublicKey(), key), cert);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Could not restore test CA", e);
        }
    }

    /** The private key, PKCS#8 encoded, for saving. */
    public byte[] privateKeyPkcs8() { return caKeys.getPrivate().getEncoded(); }

    public X509Certificate certificate() { return caCert; }

    /** A new key pair for a citizen's "card" (EC P-256, as many eID cards use). */
    public static KeyPair newEcKeyPair() throws GeneralSecurityException {
        KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
        g.initialize(new ECGenParameterSpec("secp256r1"), RANDOM);
        return g.generateKeyPair();
    }

    /**
     * Issues a personal certificate.
     *
     * @param serialNumberAttribute the personal number exactly as it should
     *        appear in the certificate, e.g. "PNOBG-8001010001"
     * @param qualifiedPolicyOid    policy OID to embed, or null for a
     *        non-qualified (low assurance) certificate
     */
    public X509Certificate issue(String commonName, String serialNumberAttribute,
                                 java.security.PublicKey subjectKey, String qualifiedPolicyOid,
                                 Duration validity) {
        try {
            X500Name subject = new X500NameBuilder(BCStyle.INSTANCE)
                .addRDN(BCStyle.C, "BG")
                .addRDN(BCStyle.CN, commonName)
                .addRDN(BCStyle.SERIALNUMBER, serialNumberAttribute)
                .build();
            Instant now = Instant.now();
            X509v3CertificateBuilder b = new JcaX509v3CertificateBuilder(
                caName, serial(), Date.from(now.minus(Duration.ofMinutes(5))),
                Date.from(now.plus(validity)), subject, subjectKey);
            b.addExtension(Extension.basicConstraints, true, new BasicConstraints(false));
            b.addExtension(Extension.keyUsage, true,
                new KeyUsage(KeyUsage.digitalSignature | KeyUsage.nonRepudiation));
            if (qualifiedPolicyOid != null) {
                b.addExtension(Extension.certificatePolicies, false, new CertificatePolicies(
                    new PolicyInformation(new ASN1ObjectIdentifier(qualifiedPolicyOid))));
            }
            return toCert(b, caKeys);
        } catch (Exception e) {
            throw new IllegalStateException("Could not issue certificate", e);
        }
    }

    public void revoke(X509Certificate cert) {
        revoked.put(cert.getSerialNumber(), Instant.now());
    }

    /** A fresh, signed revocation list, valid for one day. */
    public X509CRL currentCrl() {
        try {
            Instant now = Instant.now();
            X509v2CRLBuilder b = new X509v2CRLBuilder(caName, Date.from(now.minusSeconds(1)));
            b.setNextUpdate(Date.from(now.plus(Duration.ofDays(1))));
            revoked.forEach((serial, at) -> b.addCRLEntry(serial, Date.from(at), CRLReason.keyCompromise));
            return new JcaX509CRLConverter().getCRL(b.build(signer(caKeys)));
        } catch (Exception e) {
            throw new IllegalStateException("Could not build CRL", e);
        }
    }

    // ----------------------------------------------------------------- internals

    private static X509Certificate toCert(X509v3CertificateBuilder b, KeyPair signerKeys)
            throws OperatorCreationException, GeneralSecurityException {
        return new JcaX509CertificateConverter().getCertificate(b.build(signer(signerKeys)));
    }

    private static ContentSigner signer(KeyPair keys) throws OperatorCreationException {
        return new JcaContentSignerBuilder("SHA256withECDSA").build(keys.getPrivate());
    }

    private static BigInteger serial() {
        return new BigInteger(64, RANDOM).abs().add(BigInteger.ONE);
    }
}
