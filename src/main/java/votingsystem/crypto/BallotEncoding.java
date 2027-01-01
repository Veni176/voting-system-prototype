package votingsystem.crypto;

import java.math.BigInteger;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.HexFormat;

/**
 * Packs {@code (tracker, candidateCode)} into an ElGamal group element and back.
 *
 * <p>Binary layout of the 16-byte plaintext integer {@code M} (128 bits, always
 * {@code < q} for any group with {@code q > 2^128}):
 * <pre>
 * bytes [0..1]  : magic 'V', 'S' (0x56, 0x53)
 * bytes [2..3]  : unsigned 16-bit big-endian candidateCode (> 0)
 * bytes [4..15] : 12 random tracker bytes (96 bits, 24 lowercase hex chars)
 * </pre>
 *
 * <p>To place {@code M} inside the order-{@code q} subgroup {@code G_q}, we map
 * {@code m = M^2 mod p}. Because {@code p = 2q + 1} with odd prime {@code q}
 * satisfies {@code p ≡ 3 (mod 4)}, the square roots of {@code m} are
 * {@code ±m^((p+1)/4) mod p}; since {@code 1 <= M < q = (p-1)/2}, the unique
 * root smaller than {@code q} is always {@code M}.
 */
public final class BallotEncoding {

    public static final int TRACKER_BYTES = 12;
    public static final int TRACKER_HEX_LEN = TRACKER_BYTES * 2;
    private static final int PAYLOAD_BYTES = 16;
    private static final byte MAGIC_0 = 0x56; // 'V'
    private static final byte MAGIC_1 = 0x53; // 'S'
    private static final SecureRandom RANDOM = new SecureRandom();

    private BallotEncoding() { }

    public record Decoded(String tracker, int candidateCode, boolean validFormat) { }

    /** 96 random bits as 24 lowercase hex characters. */
    public static String randomTracker() {
        byte[] b = new byte[TRACKER_BYTES];
        RANDOM.nextBytes(b);
        return HexFormat.of().formatHex(b);
    }

    public static boolean isValidTracker(String tracker) {
        return tracker != null && tracker.matches("^[0-9a-f]{" + TRACKER_HEX_LEN + "}$");
    }

    /** Encodes {@code (tracker, candidateCode)} into a group element {@code m in G_q}. */
    public static BigInteger encode(ElGamalGroup group, String trackerHex, short candidateCode) {
        if (!isValidTracker(trackerHex)) {
            throw new IllegalArgumentException("Tracker must be " + TRACKER_HEX_LEN + " lowercase hex chars");
        }
        if (candidateCode <= 0) {
            throw new IllegalArgumentException("Candidate code must be positive");
        }
        byte[] buf = new byte[PAYLOAD_BYTES];
        buf[0] = MAGIC_0;
        buf[1] = MAGIC_1;
        buf[2] = (byte) ((candidateCode >>> 8) & 0xff);
        buf[3] = (byte) (candidateCode & 0xff);
        byte[] tr = HexFormat.of().parseHex(trackerHex);
        System.arraycopy(tr, 0, buf, 4, TRACKER_BYTES);

        BigInteger M = new BigInteger(1, buf);
        if (M.compareTo(group.q()) >= 0) {
            throw new IllegalArgumentException("Plaintext exceeds subgroup order q");
        }
        return M.multiply(M).mod(group.p());
    }

    /**
     * Recovers {@code (tracker, candidateCode)} from a decrypted group element.
     * Malformed ballots (e.g. from a voter who encrypted garbage) never crash the
     * tally: they return {@code validFormat = false} so the register shows them
     * transparently as {@code INVALID_CANDIDATE}.
     */
    public static Decoded decode(ElGamalGroup group, BigInteger m) {
        if (!group.isSubgroupElement(m)) {
            return new Decoded(fallbackTracker(m), -1, false);
        }
        BigInteger exp = group.p().add(BigInteger.ONE).shiftRight(2);
        BigInteger r = m.modPow(exp, group.p());
        BigInteger M = r.compareTo(group.q()) < 0 ? r : group.p().subtract(r);

        byte[] raw = M.toByteArray();
        // Strip optional leading sign byte 0x00 produced by BigInteger.toByteArray()
        int start = (raw.length > 1 && raw[0] == 0) ? 1 : 0;
        int len = raw.length - start;
        if (len > PAYLOAD_BYTES) {
            return new Decoded(fallbackTracker(m), -1, false);
        }
        byte[] buf = new byte[PAYLOAD_BYTES];
        System.arraycopy(raw, start, buf, PAYLOAD_BYTES - len, len);

        if (buf[0] != MAGIC_0 || buf[1] != MAGIC_1) {
            return new Decoded(fallbackTracker(m), -1, false);
        }
        int code = ((buf[2] & 0xff) << 8) | (buf[3] & 0xff);
        String tracker = HexFormat.of().formatHex(Arrays.copyOfRange(buf, 4, PAYLOAD_BYTES));
        return new Decoded(tracker, code, code > 0);
    }

    private static String fallbackTracker(BigInteger m) {
        String hex = m == null ? "00" : Hashes.sha256Hex(m.toString(16));
        return "invalid-" + hex.substring(0, 16);
    }
}
