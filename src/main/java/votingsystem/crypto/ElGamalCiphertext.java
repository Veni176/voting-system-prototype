package votingsystem.crypto;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Exponential/multiplicative ElGamal ciphertext {@code (c1, c2) = (g^r mod p, m * y^r mod p)}
 * plus an optional Schnorr proof of knowledge of {@code r} (the plaintext-knowledge proof).
 *
 * <p>Stored on {@code bulletin_board.ciphertext} as canonical UTF-8 JSON so the
 * browser, the server, and the standalone verifier produce and hash the exact same bytes.
 */
public record ElGamalCiphertext(BigInteger c1, BigInteger c2, PlaintextProof pok) {

    public record PlaintextProof(BigInteger a, BigInteger z) { }

    private static final Pattern C1_PAT = Pattern.compile("\"c1\"\\s*:\\s*\"([0-9a-fA-F]+)\"");
    private static final Pattern C2_PAT = Pattern.compile("\"c2\"\\s*:\\s*\"([0-9a-fA-F]+)\"");
    private static final Pattern POK_PAT = Pattern.compile(
        "\"pok\"\\s*:\\s*\\{[^}]*\"a\"\\s*:\\s*\"([0-9a-fA-F]+)\"[^}]*\"z\"\\s*:\\s*\"([0-9a-fA-F]+)\"[^}]*}");

    public ElGamalCiphertext {
        if (c1 == null || c2 == null) throw new IllegalArgumentException("c1 and c2 are required");
    }

    public ElGamalCiphertext withoutProof() {
        return new ElGamalCiphertext(c1, c2, null);
    }

    /** Canonical JSON representation (exact key order, lowercase hex, no spaces). */
    public String toJson() {
        StringBuilder sb = new StringBuilder();
        sb.append("{\"v\":1,\"c1\":\"").append(c1.toString(16))
            .append("\",\"c2\":\"").append(c2.toString(16)).append("\"");
        if (pok != null) {
            sb.append(",\"pok\":{\"a\":\"").append(pok.a().toString(16))
                .append("\",\"z\":\"").append(pok.z().toString(16)).append("\"}");
        }
        sb.append('}');
        return sb.toString();
    }

    public byte[] toBytes() {
        return toJson().getBytes(StandardCharsets.UTF_8);
    }

    public static ElGamalCiphertext fromBytes(byte[] bytes) {
        if (bytes == null || bytes.length == 0) throw new IllegalArgumentException("Empty ciphertext");
        return fromJson(new String(bytes, StandardCharsets.UTF_8));
    }

    public static ElGamalCiphertext fromJson(String json) {
        if (json == null || json.isBlank()) throw new IllegalArgumentException("Empty ciphertext JSON");
        BigInteger c1 = matchHex(C1_PAT, json, "c1");
        BigInteger c2 = matchHex(C2_PAT, json, "c2");
        PlaintextProof pok = null;
        Matcher pm = POK_PAT.matcher(json);
        if (pm.find()) {
            pok = new PlaintextProof(new BigInteger(pm.group(1), 16), new BigInteger(pm.group(2), 16));
        }
        return new ElGamalCiphertext(c1, c2, pok);
    }

    /**
     * Schnorr NIZK proof of knowledge of {@code r} such that {@code c1 = g^r mod p},
     * bound via Fiat-Shamir to {@code (contestId, c1, c2)}. This stops ballot copying
     * and malleability attacks where a voter replays or modifies another voter's ciphertext.
     */
    public static PlaintextProof createPok(ElGamalGroup group, UUID contestId,
                                           BigInteger c1, BigInteger c2, BigInteger r) {
        BigInteger w = group.randomScalar();
        BigInteger a = group.g().modPow(w, group.p());
        BigInteger e = pokChallenge(group, contestId, c1, c2, a);
        BigInteger z = w.add(e.multiply(r)).mod(group.q());
        return new PlaintextProof(a, z);
    }

    /** Verifies group membership of {@code c1, c2} and the Schnorr PoK bound to {@code contestId}. */
    public boolean verifyWithPok(ElGamalGroup group, UUID contestId) {
        if (!group.isSubgroupElement(c1) || !group.isSubgroupElement(c2)) return false;
        if (pok == null || !group.isSubgroupElement(pok.a())) return false;
        if (pok.z().signum() < 0 || pok.z().compareTo(group.q()) >= 0) return false;

        BigInteger e = pokChallenge(group, contestId, c1, c2, pok.a());
        BigInteger lhs = group.g().modPow(pok.z(), group.p());
        BigInteger rhs = pok.a().multiply(c1.modPow(e, group.p())).mod(group.p());
        return lhs.equals(rhs);
    }

    private static BigInteger pokChallenge(ElGamalGroup group, UUID contestId,
                                           BigInteger c1, BigInteger c2, BigInteger a) {
        return group.hashToScalar("voting-system:pok:v1",
            contestId.toString(), c1.toString(16), c2.toString(16), a.toString(16));
    }

    private static BigInteger matchHex(Pattern p, String json, String name) {
        Matcher m = p.matcher(json);
        if (!m.find()) throw new IllegalArgumentException("Missing ciphertext field: " + name);
        return new BigInteger(m.group(1), 16);
    }
}
