package votingsystem.auth;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import votingsystem.PostgresTestBase;
import votingsystem.TestEgn;
import votingsystem.identity.IdentityException;
import votingsystem.identity.SignedChallenge;
import votingsystem.identity.VoterKeyService;
import votingsystem.mockeid.MockEidProvider;
import votingsystem.mockeid.TestCertificateAuthority;
import votingsystem.registry.Eligibility;
import votingsystem.setup.ElectionSetupService;

import java.security.KeyPair;
import java.security.Signature;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The whole login path against a real database and the mock eID: every way a
 * login should succeed, and every way it should fail.
 */
class LoginServiceTest extends PostgresTestBase {

    @Autowired LoginService login;
    @Autowired SessionService sessions;
    @Autowired MockEidProvider eid;
    @Autowired ElectionSetupService setup;
    @Autowired VoterKeyService keys;
    @Autowired JdbcTemplate jdbc;

    String district;
    String egn;
    static final String PIN = "1234";

    @BeforeEach
    void enrollVoter() {
        // No election is needed to log in: a voter logs in once and then sees
        // whatever runs in their district (possibly nothing).
        district = "D" + UUID.randomUUID().toString().substring(0, 6);
        setup.createDistrict(district, district, "MUNICIPALITY");

        egn = TestEgn.random();
        addCitizen(egn, LocalDate.now().minusYears(30), true);
        eid.enroll("PNOBG-" + egn, "Test Voter", PIN, true);
    }

    // ---------------------------------------------------------------- helpers

    void addCitizen(String nationalId, LocalDate born, boolean eligible) {
        jdbc.update("INSERT INTO citizens (national_id, birth_date, eligible, district_id) VALUES (?, ?, ?, ?)",
            nationalId, java.sql.Date.valueOf(born), eligible, district);
    }

    /** What the browser + card would do: get a challenge, sign the payload with the eID. */
    SignedChallenge signWithEid(String who, String nonce) {
        var r = eid.sign(who, PIN, LoginPayload.voterBytes(nonce));
        return new SignedChallenge(r.signature(), der(r.chain()));
    }

    static List<byte[]> der(List<X509Certificate> chain) {
        return chain.stream().map(c -> {
            try { return c.getEncoded(); } catch (Exception e) { throw new IllegalStateException(e); }
        }).toList();
    }

    VoterSession loginAs(String who) {
        String nonce = login.challenge().nonce();
        return login.login("qes", nonce, signWithEid(who, nonce));
    }

    // ---------------------------------------------------------------- success

    @Test
    void validEidLoginOpensASessionWithTheRegistersDistrict() {
        VoterSession s = loginAs(egn);

        assertThat(s.districtId()).isEqualTo(district);
        assertThat(s.voterKey()).isEqualTo(keys.voterKey(egn));
        assertThat(sessions.find(s.id())).hasValueSatisfying(found -> {
            assertThat(found.voterKey()).isEqualTo(s.voterKey());
            assertThat(found.districtId()).isEqualTo(district);
        });
        // The session row holds the HMAC, never the national ID.
        assertThat(jdbc.queryForObject("SELECT count(*) FROM sessions WHERE voter_key LIKE ?", Long.class,
            "%" + egn + "%")).isZero();
    }

    @Test
    void differentNumberFormatsInCertificatesGiveTheSameVoterKey() {
        VoterSession first = loginAs(egn);
        // A second provider writes the same person's number differently.
        eid.enroll("BG-" + egn, "Test Voter", PIN, true);
        VoterSession second = loginAs(egn);
        assertThat(second.voterKey()).isEqualTo(first.voterKey());
    }

    // ------------------------------------------------- replay and tampering

    @Test
    void aNonceWorksOnlyOnce() {
        String nonce = login.challenge().nonce();
        SignedChallenge signed = signWithEid(egn, nonce);
        login.login("qes", nonce, signed);

        assertThatThrownBy(() -> login.login("qes", nonce, signed))
            .isInstanceOf(IdentityException.class).hasMessageContaining("already used");
    }

    @Test
    void aFailedAttemptAlsoBurnsTheNonce() {
        String nonce = login.challenge().nonce();
        SignedChallenge good = signWithEid(egn, nonce);
        SignedChallenge bad = new SignedChallenge(new byte[]{1, 2, 3}, good.certificateChain());
        assertThatThrownBy(() -> login.login("qes", nonce, bad)).isInstanceOf(IdentityException.class);
        assertThatThrownBy(() -> login.login("qes", nonce, good)).isInstanceOf(IdentityException.class);
    }

    @Test
    void aNonceTheServerNeverIssuedIsRejected() {
        String fake = "B".repeat(43);
        assertThatThrownBy(() -> login.login("qes", fake, signWithEid(egn, fake)))
            .isInstanceOf(IdentityException.class);
    }

    @Test
    void anAdminLoginSignatureCannotLogInAVoter() {
        // Same person, same nonce, but the signed text is the admin-login one: the
        // domain prefix differs, so it must not open a voter session (and vice versa).
        String nonce = login.challenge().nonce();
        var r = eid.sign(egn, PIN, LoginPayload.adminBytes(nonce));
        assertThatThrownBy(() -> login.login("qes", nonce, new SignedChallenge(r.signature(), der(r.chain()))))
            .isInstanceOf(IdentityException.class).hasMessageContaining("Bad signature");
    }

    @Test
    void someoneElsesCertificateWithMySignatureIsRejected() {
        String other = TestEgn.random();
        addCitizen(other, LocalDate.now().minusYears(40), true);
        eid.enroll("PNOBG-" + other, "Other", PIN, true);

        String nonce = login.challenge().nonce();
        SignedChallenge mine = signWithEid(egn, nonce);
        SignedChallenge theirs = signWithEid(other, nonce);
        // My signature, presented with their certificate, must not log me in as them.
        SignedChallenge swapped = new SignedChallenge(mine.signature(), theirs.certificateChain());
        assertThatThrownBy(() -> login.login("qes", nonce, swapped))
            .isInstanceOf(IdentityException.class).hasMessageContaining("Bad signature");
    }

    // ------------------------------------------------------- certificates

    @Test
    void aRevokedCertificateIsRejected() {
        eid.revoke(egn);
        assertThatThrownBy(() -> loginAs(egn))
            .isInstanceOf(IdentityException.class).hasMessageContaining("revoked");
    }

    @Test
    void reEnrollingRevokesTheOldCard() {
        String nonce = login.challenge().nonce();
        SignedChallenge oldCard = signWithEid(egn, nonce);
        eid.enroll("PNOBG-" + egn, "Test Voter", PIN, true);       // new card issued
        assertThatThrownBy(() -> login.login("qes", nonce, oldCard))
            .isInstanceOf(IdentityException.class).hasMessageContaining("revoked");
    }

    @Test
    void aCertificateFromAnUntrustedCaIsRejected() throws Exception {
        // A self-made CA issuing a perfect-looking certificate for my number.
        TestCertificateAuthority rogue = new TestCertificateAuthority("Mock QES Root CA");
        KeyPair keys = TestCertificateAuthority.newEcKeyPair();
        X509Certificate forged = rogue.issue("Test Voter", "PNOBG-" + egn, keys.getPublic(),
            "0.4.0.194112.1.2", Duration.ofDays(30));

        String nonce = login.challenge().nonce();
        Signature s = Signature.getInstance("SHA256withECDSA");
        s.initSign(keys.getPrivate());
        s.update(LoginPayload.voterBytes(nonce));
        SignedChallenge signed = new SignedChallenge(s.sign(), der(List.of(forged)));

        assertThatThrownBy(() -> login.login("qes", nonce, signed))
            .isInstanceOf(IdentityException.class).hasMessageContaining("trusted");
    }

    @Test
    void aNonQualifiedCertificateIsTooWeak() {
        eid.enroll("PNOBG-" + egn, "Test Voter", PIN, false);
        assertThatThrownBy(() -> loginAs(egn))
            .isInstanceOf(IdentityException.class).hasMessageContaining("Assurance level too low");
    }

    @Test
    void anUnknownProviderIsRejected() {
        String nonce = login.challenge().nonce();
        assertThatThrownBy(() -> login.login("some-bank", nonce, signWithEid(egn, nonce)))
            .isInstanceOf(IdentityException.class).hasMessageContaining("Unknown identity provider");
    }

    // ------------------------------------------------------------------- PIN

    @Test
    void wrongPinIsRefusedAndThreeWrongPinsLockTheCard() {
        byte[] payload = "x".getBytes();
        for (int i = 0; i < 3; i++) {
            assertThatThrownBy(() -> eid.sign(egn, "0000", payload)).hasMessageContaining("Wrong PIN");
        }
        assertThatThrownBy(() -> eid.sign(egn, PIN, payload)).hasMessageContaining("locked");
    }

    // ------------------------------------------------------------ eligibility

    @Test
    void underageCitizenIsNotEligible() {
        String young = TestEgn.random();
        addCitizen(young, LocalDate.now().minusYears(17), true);
        eid.enroll("PNOBG-" + young, "Young", PIN, true);
        assertThatThrownBy(() -> loginAs(young))
            .isInstanceOfSatisfying(NotEligibleException.class,
                e -> assertThat(e.reason()).isEqualTo(Eligibility.Status.UNDERAGE));
    }

    @Test
    void disqualifiedCitizenIsNotEligible() {
        String d = TestEgn.random();
        addCitizen(d, LocalDate.now().minusYears(50), false);
        eid.enroll("PNOBG-" + d, "Disq", PIN, true);
        assertThatThrownBy(() -> loginAs(d))
            .isInstanceOfSatisfying(NotEligibleException.class,
                e -> assertThat(e.reason()).isEqualTo(Eligibility.Status.DISQUALIFIED));
    }

    @Test
    void personMissingFromTheRegisterIsNotEligible() {
        String ghost = TestEgn.random();
        eid.enroll("PNOBG-" + ghost, "Ghost", PIN, true);   // has an eID, but isn't in the register
        assertThatThrownBy(() -> loginAs(ghost))
            .isInstanceOfSatisfying(NotEligibleException.class,
                e -> assertThat(e.reason()).isEqualTo(Eligibility.Status.NOT_IN_REGISTER));
    }

    // ---------------------------------------------------------- no election needed

    @Test
    void loginWorksWhenNoElectionIsRunning() {
        assertThat(loginAs(egn).districtId()).isEqualTo(district);
    }

    @Test
    void expiredSessionsAreNotFound() {
        VoterSession s = loginAs(egn);
        jdbc.update("UPDATE sessions SET expires_at = now() - interval '1 second' WHERE id = ?", s.id());
        assertThat(sessions.find(s.id())).isEmpty();
    }
}
