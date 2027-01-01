package votingsystem.identity;

import java.util.Locale;

/**
 * Turns every way a provider might write a Bulgarian personal number (EGN)
 * into one canonical form: exactly 10 digits.
 *
 * <p>This matters for one-person-one-vote: if Bank A sends "BG-8001011234"
 * and a certificate says "PNOBG-8001011234", both must give the same voter key.
 * All normalization lives here and nowhere else.
 */
public final class NationalIdNormalizer {

    /** EGN check-digit weights, as defined for the Bulgarian personal number. */
    private static final int[] WEIGHTS = {2, 4, 8, 5, 10, 9, 7, 3, 6};

    private NationalIdNormalizer() { }

    public static String normalize(String raw) {
        if (raw == null) throw new IdentityException("No national ID");
        String s = raw.trim().toUpperCase(Locale.ROOT);
        // ETSI EN 319 412-1 writes it as "PNOBG-<number>"; some sources use "BG-".
        s = s.replaceFirst("^(PNOBG-|PNO:BG-|BG-)", "");
        s = s.replaceAll("[\\s-]", "");                // spaces and dashes inside the number
        if (!s.matches("\\d{10}")) throw new IdentityException("Unexpected national ID format");
        if (!checkDigitValid(s)) throw new IdentityException("National ID check digit is wrong");
        return s;
    }

    /** True if the 10th digit matches the weighted sum of the first nine. */
    public static boolean checkDigitValid(String tenDigits) {
        return tenDigits.charAt(9) - '0' == checkDigit(tenDigits.substring(0, 9));
    }

    /** Check digit for the first nine digits: weighted sum mod 11, where 10 becomes 0. */
    public static int checkDigit(String nineDigits) {
        int sum = 0;
        for (int i = 0; i < 9; i++) sum += (nineDigits.charAt(i) - '0') * WEIGHTS[i];
        int r = sum % 11;
        return r == 10 ? 0 : r;
    }
}
