package votingsystem;

import votingsystem.identity.NationalIdNormalizer;

import java.util.concurrent.ThreadLocalRandom;

/** Makes random personal numbers with a correct check digit, unique enough for one test run. */
public final class TestEgn {
    private TestEgn() { }

    public static String random() {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < 9; i++) s.append(ThreadLocalRandom.current().nextInt(10));
        return s.toString() + NationalIdNormalizer.checkDigit(s.toString());
    }
}
