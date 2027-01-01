package votingsystem.identity;

import org.junit.jupiter.api.Test;
import votingsystem.TestEgn;
import votingsystem.config.VotingProperties;

import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class VoterKeyServiceTest {

    static VoterKeyService withPepper(byte[] pepper) {
        return new VoterKeyService(new VotingProperties(
            Base64.getEncoder().encodeToString(pepper), null, null, null, null, null, null));
    }

    final VoterKeyService keys = withPepper("0123456789abcdef0123456789abcdef".getBytes());

    @Test
    void sameNumberInAnyFormatGivesTheSameKey() {
        String egn = TestEgn.random();
        String k = keys.voterKey(egn);
        assertThat(k).matches("[0-9a-f]{64}");
        assertThat(keys.voterKey("PNOBG-" + egn)).isEqualTo(k);
        assertThat(keys.voterKey("BG-" + egn)).isEqualTo(k);
    }

    @Test
    void differentPeopleGetDifferentKeys() {
        assertThat(keys.voterKey(TestEgn.random())).isNotEqualTo(keys.voterKey(TestEgn.random()));
    }

    @Test
    void withoutThePepperTheKeyCantBeRecomputed() {
        String egn = TestEgn.random();
        VoterKeyService other = withPepper("ffffffffffffffffffffffffffffffff".getBytes());
        assertThat(other.voterKey(egn)).isNotEqualTo(keys.voterKey(egn));
    }

    @Test
    void missingOrShortPepperStopsTheApp() {
        assertThatThrownBy(() -> new VoterKeyService(new VotingProperties("", null, null, null, null, null, null)))
            .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> withPepper(new byte[16]))
            .isInstanceOf(IllegalStateException.class);
    }
}
