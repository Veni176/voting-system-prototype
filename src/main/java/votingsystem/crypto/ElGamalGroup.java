package votingsystem.crypto;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Safe-prime Schnorr group {@code (p, q, g)} where {@code p = 2q + 1} and {@code g}
 * generates the prime-order-{@code q} subgroup of quadratic residues modulo {@code p}.
 *
 * <p>Working inside the order-{@code q} subgroup ensures DDH holds (no Legendre-symbol
 * leakage), {@code p ≡ 3 (mod 4)} makes square-root decoding deterministic, and
 * Lagrange interpolation in Shamir secret sharing runs modulo prime {@code q}.
 */
public record ElGamalGroup(BigInteger p, BigInteger q, BigInteger g) {

    private static final SecureRandom RANDOM = new SecureRandom();

    /** RFC 3526 Group 14 (2048-bit MODP safe prime, g = 2 has order q). */
    public static final ElGamalGroup STANDARD_2048 = ofHex(
        "ffffffffffffffffc90fdaa22168c234c4c6628b80dc1cd1"
            + "29024e088a67cc74020bbea63b139b22514a08798e3404dd"
            + "ef9519b3cd3a431b302b0a6df25f14374fe1356d6d51c245"
            + "e485b576625e7ec6f44c42e9a637ed6b0bff5cb6f406b7ed"
            + "ee386bfb5a899fa5ae9f24117c4b1fe649286651ece45b3d"
            + "c2007cb8a163bf0598da48361c55d39a69163fa8fd24cf5f"
            + "83655d23dca3ad961c62f356208552bb9ed529077096966d"
            + "670c354e4abc9804f1746c08ca18217c32905e462e36ce3b"
            + "e39e772c180e86039b2783a2ec07a28fb5c55df06f4c52c9"
            + "de2bcbf6955817183995497cea956ae515d2261898fa0510"
            + "15728e5a8aacaa68ffffffffffffffff",
        "2");

    private static final Pattern FIELD_PATTERN = Pattern.compile("\"(p|q|g)\"\\s*:\\s*\"([0-9a-fA-F]+)\"");

    public ElGamalGroup {
        if (p == null || q == null || g == null) throw new IllegalArgumentException("Group parameters must be non-null");
        if (q.bitLength() < 129) throw new IllegalArgumentException("Subgroup order q must exceed 128 bits");
        if (!p.equals(q.shiftLeft(1).add(BigInteger.ONE))) {
            throw new IllegalArgumentException("p must equal 2q + 1 (safe prime)");
        }
        if (!q.isProbablePrime(50) || !p.isProbablePrime(50)) {
            throw new IllegalArgumentException("p and q must be prime");
        }
        if (g.compareTo(BigInteger.ONE) <= 0 || g.compareTo(p) >= 0) {
            throw new IllegalArgumentException("g must be in (1, p)");
        }
        if (!g.modPow(q, p).equals(BigInteger.ONE)) {
            throw new IllegalArgumentException("g must generate the order-q subgroup");
        }
    }

    public static ElGamalGroup ofHex(String pHex, String gHex) {
        BigInteger p = new BigInteger(pHex, 16);
        BigInteger q = p.subtract(BigInteger.ONE).shiftRight(1);
        BigInteger g = new BigInteger(gHex, 16);
        return new ElGamalGroup(p, q, g);
    }

    /** Generates a fresh safe-prime group of {@code bitLength} bits (for fast tests). */
    public static ElGamalGroup generate(int bitLength) {
        if (bitLength < 160) throw new IllegalArgumentException("bitLength must be >= 160");
        while (true) {
            BigInteger q = BigInteger.probablePrime(bitLength - 1, RANDOM);
            BigInteger p = q.shiftLeft(1).add(BigInteger.ONE);
            if (!p.isProbablePrime(50)) continue;
            for (BigInteger candidate = BigInteger.TWO; candidate.compareTo(BigInteger.valueOf(64)) < 0;
                 candidate = candidate.add(BigInteger.ONE)) {
                BigInteger g = candidate.multiply(candidate).mod(p);
                if (g.compareTo(BigInteger.ONE) > 0 && g.modPow(q, p).equals(BigInteger.ONE)) {
                    return new ElGamalGroup(p, q, g);
                }
            }
        }
    }

    /** True if {@code group_params} JSON defines a real {@code (p, q, g)} group (not a stub {@code "{}"}). */
    public static boolean isConfigured(String json) {
        if (json == null || json.isBlank()) return false;
        return json.contains("\"p\"") && json.contains("\"q\"") && json.contains("\"g\"");
    }

    public static ElGamalGroup fromJson(String json) {
        if (json == null) throw new IllegalArgumentException("Missing group_params");
        BigInteger p = null, q = null, g = null;
        Matcher m = FIELD_PATTERN.matcher(json);
        while (m.find()) {
            BigInteger v = new BigInteger(m.group(2), 16);
            switch (m.group(1)) {
                case "p" -> p = v;
                case "q" -> q = v;
                case "g" -> g = v;
            }
        }
        if (p == null || q == null || g == null) {
            throw new IllegalArgumentException("Invalid group_params JSON");
        }
        return new ElGamalGroup(p, q, g);
    }

    public String toJson() {
        return "{\"p\":\"" + p.toString(16) + "\",\"q\":\"" + q.toString(16) + "\",\"g\":\"" + g.toString(16) + "\"}";
    }

    /** Random scalar uniformly in {@code [1, q - 1]}. */
    public BigInteger randomScalar() {
        BigInteger r;
        do {
            r = new BigInteger(q.bitLength(), RANDOM);
        } while (r.signum() <= 0 || r.compareTo(q) >= 0);
        return r;
    }

    /** True iff {@code 1 <= x < p} and {@code x^q mod p == 1}. */
    public boolean isSubgroupElement(BigInteger x) {
        return x != null
            && x.compareTo(BigInteger.ONE) >= 0
            && x.compareTo(p) < 0
            && x.modPow(q, p).equals(BigInteger.ONE);
    }

    /** True iff {@code x} is in the order-{@code q} subgroup and {@code x != 1}. */
    public boolean isNonIdentitySubgroupElement(BigInteger x) {
        return x != null && x.compareTo(BigInteger.ONE) > 0 && isSubgroupElement(x);
    }

    /** Deterministically hashes domain-separated strings to a scalar in {@code [0, q - 1]}. */
    public BigInteger hashToScalar(String domain, String... parts) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(domain.getBytes(StandardCharsets.UTF_8));
            for (String part : parts) {
                md.update((byte) '|');
                md.update(part.getBytes(StandardCharsets.UTF_8));
            }
            return new BigInteger(1, md.digest()).mod(q);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    /**
     * Derives {@code count} verifiable independent generators in {@code G_q \ {1}}
     * for a contest's shuffle commitment key, via hash-and-square.
     */
    public List<BigInteger> deriveGenerators(UUID contestId, int count) {
        List<BigInteger> gens = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int attempt = 0;
            while (true) {
                BigInteger h = hashToInt("voting-system:gen:v1|" + contestId + "|" + i + "|" + attempt);
                BigInteger sq = h.modPow(BigInteger.TWO, p);
                if (sq.compareTo(BigInteger.ONE) > 0 && !sq.equals(g) && !gens.contains(sq)) {
                    gens.add(sq);
                    break;
                }
                attempt++;
            }
        }
        return gens;
    }

    private BigInteger hashToInt(String input) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(input.getBytes(StandardCharsets.UTF_8));
            return new BigInteger(1, d).mod(p.subtract(BigInteger.TWO)).add(BigInteger.TWO);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
