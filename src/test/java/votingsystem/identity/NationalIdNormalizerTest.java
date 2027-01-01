package votingsystem.identity;

import org.junit.jupiter.api.Test;
import votingsystem.TestEgn;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Plain unit test: no Spring, no database. */
class NationalIdNormalizerTest {

    @Test
    void everyKnownFormatBecomesTheSameTenDigits() {
        String egn = TestEgn.random();
        assertThat(NationalIdNormalizer.normalize(egn)).isEqualTo(egn);
        assertThat(NationalIdNormalizer.normalize("PNOBG-" + egn)).isEqualTo(egn);
        assertThat(NationalIdNormalizer.normalize("pnobg-" + egn)).isEqualTo(egn);
        assertThat(NationalIdNormalizer.normalize("PNO:BG-" + egn)).isEqualTo(egn);
        assertThat(NationalIdNormalizer.normalize("BG-" + egn)).isEqualTo(egn);
        assertThat(NationalIdNormalizer.normalize("  " + egn.substring(0, 6) + " " + egn.substring(6) + " "))
            .isEqualTo(egn);
    }

    @Test
    void wrongLengthOrLettersAreRejected() {
        assertThatThrownBy(() -> NationalIdNormalizer.normalize("123")).isInstanceOf(IdentityException.class);
        assertThatThrownBy(() -> NationalIdNormalizer.normalize("12345678901")).isInstanceOf(IdentityException.class);
        assertThatThrownBy(() -> NationalIdNormalizer.normalize("ABCDEFGHIJ")).isInstanceOf(IdentityException.class);
        assertThatThrownBy(() -> NationalIdNormalizer.normalize(null)).isInstanceOf(IdentityException.class);
    }

    @Test
    void otherCountriesArePrefixedDifferentlyAndRejected() {
        String egn = TestEgn.random();
        assertThatThrownBy(() -> NationalIdNormalizer.normalize("PNORO-" + egn))
            .isInstanceOf(IdentityException.class);
    }

    @Test
    void aTypoIsCaughtByTheCheckDigit() {
        String egn = TestEgn.random();
        char last = egn.charAt(9);
        String typo = egn.substring(0, 9) + (char) ('0' + (last - '0' + 1) % 10);
        assertThatThrownBy(() -> NationalIdNormalizer.normalize(typo))
            .isInstanceOf(IdentityException.class)
            .hasMessageContaining("check digit");
    }

    @Test
    void checkDigitMatchesAKnownValidNumber() {
        // 7501020018 is the example EGN used in Bulgarian documentation.
        assertThat(NationalIdNormalizer.checkDigitValid("7501020018")).isTrue();
    }
}
