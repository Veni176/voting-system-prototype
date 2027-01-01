package votingsystem.mockeid;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import votingsystem.config.PepperSeal;
import org.springframework.stereotype.Component;
import votingsystem.config.VotingProperties;
import votingsystem.identity.NationalIdNormalizer;
import votingsystem.identity.TrustSource;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.cert.X509CRL;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Pretends to be a citizen's eID: a card (or provider app) that holds a private
 * key and signs only after the correct PIN.
 *
 * <p>In reality the private key never leaves the card or the provider's HSM,
 * and the voting server never sees the PIN. Here everything is in one process
 * for convenience, but the voting code only ever sees what a real provider
 * returns: a signature and a certificate chain.
 *
 * <p>Enabled only when {@code voting.mock-eid.enabled=true}.
 */
@Component
@ConditionalOnProperty(name = "voting.mock-eid.enabled", havingValue = "true")
public class MockEidProvider implements TrustSource {

    static final int MAX_PIN_ATTEMPTS = 3;

    private final String qualifiedPolicyOid;
    private final Map<String, Card> cards = new ConcurrentHashMap<>();   // by normalized national ID
    private final JdbcTemplate jdbc;
    private final PepperSeal sealer;
    /** Loaded from the database on first use (see {@link #ca()}). */
    private volatile TestCertificateAuthority ca;

    public MockEidProvider(VotingProperties props, JdbcTemplate jdbc) {
        this.qualifiedPolicyOid = props.qualifiedPolicyOid();
        this.jdbc = jdbc;
        this.sealer = new PepperSeal(props.pepper(), "voting-system:mock-eid-ca-seal:v1");
    }

    /**
     * The root, the same one across restarts: created and saved the first time,
     * then read back. Signatures on ballots cast before a restart still chain to
     * it, so the signature check after the count still works.
     */
    private TestCertificateAuthority ca() {
        TestCertificateAuthority c = ca;
        if (c != null) return c;
        synchronized (this) {
            if (ca == null) ca = loadOrCreateCa();
            return ca;
        }
    }

    private TestCertificateAuthority loadOrCreateCa() {
        TestCertificateAuthority saved = readCa();
        if (saved != null) return saved;
        TestCertificateAuthority fresh = new TestCertificateAuthority("Mock QES Root CA");
        try {
            jdbc.update("INSERT INTO mock_eid_ca (id, certificate, sealed_key) VALUES (1, ?, ?) ON CONFLICT (id) DO NOTHING",
                fresh.certificate().getEncoded(), sealer.seal(fresh.privateKeyPkcs8(), CA_AAD));
        } catch (java.security.cert.CertificateEncodingException e) {
            throw new IllegalStateException(e);
        }
        // Another instance may have saved one first: everyone uses the saved one.
        return readCa();
    }

    private static final String CA_AAD = "mock-eid-ca|1";

    private TestCertificateAuthority readCa() {
        return jdbc.query("SELECT certificate, sealed_key FROM mock_eid_ca WHERE id = 1",
            rs -> rs.next() ? TestCertificateAuthority.restore(sealer.open(rs.getBytes(2), CA_AAD), rs.getBytes(1)) : null);
    }

    /** What a real provider returns after a successful signing. */
    public record SignResult(byte[] signature, List<X509Certificate> chain) { }

    public static class PinException extends RuntimeException {
        public PinException(String message) { super(message); }
    }

    /**
     * Simulates in-person issuance: a clerk checked the person's ID, so a card
     * is issued. Re-enrolling replaces (and revokes) the previous card.
     *
     * @param nationalIdAsWritten how the number is written into the
     *        certificate; normally "PNOBG-" + EGN, other forms are for testing
     * @param qualified false issues a low-assurance certificate (for tests)
     */
    public void enroll(String nationalIdAsWritten, String name, String pin, boolean qualified) {
        if (pin == null || !pin.matches("\\d{4,8}")) throw new PinException("PIN must be 4-8 digits");
        String id = NationalIdNormalizer.normalize(nationalIdAsWritten);
        try {
            KeyPair keys = TestCertificateAuthority.newEcKeyPair();
            X509Certificate cert = ca().issue(name, nationalIdAsWritten, keys.getPublic(),
                qualified ? qualifiedPolicyOid : null, Duration.ofDays(365));
            byte[] salt = new byte[16];
            new SecureRandom().nextBytes(salt);
            Card old = cards.put(id, new Card(keys, cert, salt, hashPin(pin, salt)));
            if (old != null) ca().revoke(old.cert);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Signs {@code payload} with the person's card if the PIN is right. */
    public SignResult sign(String nationalId, String pin, byte[] payload) {
        Card card = cards.get(NationalIdNormalizer.normalize(nationalId));
        if (card == null) throw new PinException("No card for this person");
        synchronized (card) {
            if (card.failedAttempts >= MAX_PIN_ATTEMPTS) throw new PinException("Card is locked");
            if (pin == null || !MessageDigest.isEqual(card.pinHash, hashPin(pin, card.salt))) {
                card.failedAttempts++;
                throw new PinException("Wrong PIN");
            }
            card.failedAttempts = 0;
        }
        try {
            Signature s = Signature.getInstance("SHA256withECDSA");
            s.initSign(card.keys.getPrivate());
            s.update(payload);
            return new SignResult(s.sign(), List.of(card.cert));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Simulates a lost or stolen card being reported. */
    public void revoke(String nationalId) {
        Card card = cards.get(NationalIdNormalizer.normalize(nationalId));
        if (card != null) ca().revoke(card.cert);
    }

    @Override public List<X509Certificate> trustAnchors() { return List.of(ca().certificate()); }
    @Override public List<X509CRL> crls() { return List.of(ca().currentCrl()); }

    // ----------------------------------------------------------------- internals

    private static byte[] hashPin(String pin, byte[] salt) {
        try {
            // Slow, salted hash, as for any stored secret. Short PINs are still
            // guessable offline, which is why the attempt limit exists.
            PBEKeySpec spec = new PBEKeySpec(pin.toCharArray(), salt, 100_000, 256);
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static final class Card {
        final KeyPair keys;
        final X509Certificate cert;
        final byte[] salt;
        final byte[] pinHash;
        int failedAttempts;

        Card(KeyPair keys, X509Certificate cert, byte[] salt, byte[] pinHash) {
            this.keys = keys;
            this.cert = cert;
            this.salt = salt;
            this.pinHash = pinHash;
        }
    }
}
