package votingsystem.mockeid;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import votingsystem.PostgresTestBase;
import votingsystem.TestEgn;
import votingsystem.config.PepperSeal;
import votingsystem.config.VotingProperties;

import java.nio.charset.StandardCharsets;
import java.security.Signature;
import java.security.cert.X509Certificate;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The mock eID keeps one root across restarts, so a signature made before a
 * restart still chains to the root the app trusts afterwards.
 */
class MockEidRootSurvivesRestartTest extends PostgresTestBase {

    @Autowired VotingProperties props;
    @Autowired JdbcTemplate jdbc;
    @Autowired MockEidProvider running;

    @Test
    void aSignatureFromBeforeARestartStillChainsToTheRoot() throws Exception {
        // Before the "restart": a card is issued and signs something.
        String egn = TestEgn.random();
        running.enroll("PNOBG-" + egn, "Before Restart", "1234", true);
        byte[] payload = "ballot".getBytes(StandardCharsets.UTF_8);
        MockEidProvider.SignResult signed = running.sign(egn, "1234", payload);
        X509Certificate card = signed.chain().get(0);

        // After: a new provider, as a restarted app would build it, from the same database.
        MockEidProvider restarted = new MockEidProvider(props, jdbc);
        X509Certificate root = restarted.trustAnchors().get(0);
        assertThat(root).isEqualTo(running.trustAnchors().get(0));
        card.verify(root.getPublicKey());                       // the old card's certificate chains to it
        assertThat(card.getIssuerX500Principal()).isEqualTo(root.getSubjectX500Principal());
        Signature s = Signature.getInstance("SHA256withECDSA");
        s.initVerify(card);
        s.update(payload);
        assertThat(s.verify(signed.signature())).isTrue();

        // New cards from the restarted provider chain to the same root.
        String other = TestEgn.random();
        restarted.enroll("PNOBG-" + other, "After Restart", "1234", true);
        restarted.sign(other, "1234", payload).chain().get(0).verify(root.getPublicKey());

        // The saved private key is sealed: it opens only with this pepper.
        byte[] sealed = jdbc.queryForObject("SELECT sealed_key FROM mock_eid_ca WHERE id = 1", byte[].class);
        assertThat(new PepperSeal(props.pepper(), "voting-system:mock-eid-ca-seal:v1").open(sealed, "mock-eid-ca|1"))
            .isNotEmpty();
        String otherPepper = Base64.getEncoder().encodeToString(new byte[32]);
        assertThatThrownBy(() -> new PepperSeal(otherPepper, "voting-system:mock-eid-ca-seal:v1").open(sealed, "mock-eid-ca|1"))
            .isInstanceOf(IllegalStateException.class);
    }
}
