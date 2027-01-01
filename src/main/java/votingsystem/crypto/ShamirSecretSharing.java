package votingsystem.crypto;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Shamir {@code k}-of-{@code n} threshold key generation (with Feldman VSS public shares)
 * and threshold ElGamal decryption with Chaum-Pedersen DLEQ proofs.
 *
 * <p>All polynomial arithmetic runs modulo the subgroup order {@code q}, so any
 * {@code k} trustees can reconstruct {@code c1^x mod p} in the exponent without
 * ever assembling the private key {@code x} in one place.
 */
public final class ShamirSecretSharing {

    private ShamirSecretSharing() { }

    public record TrusteeShare(int index, String name, BigInteger secretShare, BigInteger publicShare) { }

    public record KeyCeremony(
        BigInteger publicKey,
        int threshold,
        int totalTrustees,
        List<TrusteeShare> shares,
        List<BigInteger> commitments
    ) {
        public String publicKeyHex() { return publicKey.toString(16); }
    }

    /** One partial decryption {@code d = c1^{s_i} mod p} and its Chaum-Pedersen DLEQ proof. */
    public record ItemDecryption(BigInteger d, BigInteger a1, BigInteger a2, BigInteger z) { }

    public record DecryptionShareProof(
        int trusteeIdx,
        String trusteeName,
        BigInteger publicShare,
        List<ItemDecryption> items
    ) {
        public String toJson() {
            StringBuilder sb = new StringBuilder();
            sb.append("{\"v\":1,\"trusteeIdx\":").append(trusteeIdx)
                .append(",\"trustee\":\"").append(escape(trusteeName)).append("\"")
                .append(",\"publicShare\":\"").append(publicShare.toString(16)).append("\"")
                .append(",\"items\":[");
            for (int i = 0; i < items.size(); i++) {
                if (i > 0) sb.append(',');
                ItemDecryption it = items.get(i);
                sb.append("{\"d\":\"").append(it.d().toString(16))
                    .append("\",\"a1\":\"").append(it.a1().toString(16))
                    .append("\",\"a2\":\"").append(it.a2().toString(16))
                    .append("\",\"z\":\"").append(it.z().toString(16)).append("\"}");
            }
            sb.append("]}");
            return sb.toString();
        }

        public static DecryptionShareProof fromJson(String json) {
            int idx = Integer.parseInt(matchGroup(json, "\"trusteeIdx\"\\s*:\\s*(\\d+)", "trusteeIdx"));
            String name = matchGroup(json, "\"trustee\"\\s*:\\s*\"([^\"]*)\"", "trustee");
            BigInteger pub = new BigInteger(matchGroup(json, "\"publicShare\"\\s*:\\s*\"([0-9a-fA-F]+)\"", "publicShare"), 16);
            List<ItemDecryption> items = new ArrayList<>();
            Matcher m = ITEM_PAT.matcher(json);
            while (m.find()) {
                items.add(new ItemDecryption(
                    new BigInteger(m.group(1), 16),
                    new BigInteger(m.group(2), 16),
                    new BigInteger(m.group(3), 16),
                    new BigInteger(m.group(4), 16)));
            }
            return new DecryptionShareProof(idx, name, pub, items);
        }
    }

    private static final Pattern ITEM_PAT = Pattern.compile(
        "\\{\"d\":\"([0-9a-fA-F]+)\",\"a1\":\"([0-9a-fA-F]+)\",\"a2\":\"([0-9a-fA-F]+)\",\"z\":\"([0-9a-fA-F]+)\"\\}");

    /** Deals a {@code threshold}-of-{@code trusteeNames.size()} key ceremony. */
    public static KeyCeremony deal(ElGamalGroup group, int threshold, List<String> trusteeNames) {
        int n = trusteeNames.size();
        if (threshold < 1 || threshold > n) {
            throw new IllegalArgumentException("Threshold must be between 1 and " + n);
        }
        List<BigInteger> coeffs = new ArrayList<>(threshold);
        List<BigInteger> commitments = new ArrayList<>(threshold);
        for (int j = 0; j < threshold; j++) {
            BigInteger a = group.randomScalar();
            coeffs.add(a);
            commitments.add(group.g().modPow(a, group.p()));
        }
        BigInteger publicKey = commitments.get(0); // g^{a_0}

        List<TrusteeShare> shares = new ArrayList<>(n);
        for (int i = 1; i <= n; i++) {
            BigInteger x = BigInteger.valueOf(i);
            BigInteger s = BigInteger.ZERO;
            BigInteger xPow = BigInteger.ONE;
            for (BigInteger coeff : coeffs) {
                s = s.add(coeff.multiply(xPow)).mod(group.q());
                xPow = xPow.multiply(x).mod(group.q());
            }
            BigInteger pubShare = group.g().modPow(s, group.p());
            shares.add(new TrusteeShare(i, trusteeNames.get(i - 1), s, pubShare));
        }
        return new KeyCeremony(publicKey, threshold, n, shares, commitments);
    }

    /** Convenience helper with default trustee names {@code trustee-1..trustee-n}. */
    public static KeyCeremony deal(ElGamalGroup group, int threshold, int totalTrustees) {
        List<String> names = new ArrayList<>(totalTrustees);
        for (int i = 1; i <= totalTrustees; i++) names.add("trustee-" + i);
        return deal(group, threshold, names);
    }

    /** Feldman verifiable secret sharing check: {@code g^{s_i} == prod C_j^{i^j} mod p}. */
    public static boolean verifyShare(ElGamalGroup group, TrusteeShare share, List<BigInteger> commitments) {
        BigInteger lhs = group.g().modPow(share.secretShare(), group.p());
        BigInteger rhs = BigInteger.ONE;
        BigInteger i = BigInteger.valueOf(share.index());
        BigInteger iPow = BigInteger.ONE;
        for (BigInteger c : commitments) {
            rhs = rhs.multiply(c.modPow(iPow, group.p())).mod(group.p());
            iPow = iPow.multiply(i).mod(group.q());
        }
        return lhs.equals(rhs) && lhs.equals(share.publicShare());
    }

    /** Computes partial decryptions {@code d_j = c1_j^{s_i}} and Chaum-Pedersen DLEQ proofs. */
    public static DecryptionShareProof partialDecrypt(ElGamalGroup group, UUID contestId,
                                                      TrusteeShare share, List<ElGamalCiphertext> ciphertexts) {
        List<ItemDecryption> out = new ArrayList<>(ciphertexts.size());
        BigInteger p = group.p(), q = group.q(), g = group.g();
        for (int j = 0; j < ciphertexts.size(); j++) {
            BigInteger c1 = ciphertexts.get(j).c1();
            BigInteger d = c1.modPow(share.secretShare(), p);
            BigInteger w = group.randomScalar();
            BigInteger a1 = g.modPow(w, p);
            BigInteger a2 = c1.modPow(w, p);
            BigInteger e = dleqChallenge(group, contestId, share.index(), j, share.publicShare(), c1, d, a1, a2);
            BigInteger z = w.add(e.multiply(share.secretShare())).mod(q);
            out.add(new ItemDecryption(d, a1, a2, z));
        }
        return new DecryptionShareProof(share.index(), share.name(), share.publicShare(), out);
    }

    /** Verifies every Chaum-Pedersen DLEQ proof in a trustee's decryption share. */
    public static boolean verifyDecryptionShare(ElGamalGroup group, UUID contestId,
                                                BigInteger expectedPublicShare,
                                                List<ElGamalCiphertext> ciphertexts,
                                                DecryptionShareProof proof) {
        if (proof.items().size() != ciphertexts.size()) return false;
        if (expectedPublicShare != null && !expectedPublicShare.equals(proof.publicShare())) return false;
        if (!group.isSubgroupElement(proof.publicShare())) return false;

        BigInteger p = group.p(), q = group.q(), g = group.g();
        for (int j = 0; j < ciphertexts.size(); j++) {
            BigInteger c1 = ciphertexts.get(j).c1();
            ItemDecryption it = proof.items().get(j);
            if (!group.isSubgroupElement(it.d()) || !group.isSubgroupElement(it.a1())
                || !group.isSubgroupElement(it.a2())) return false;
            if (it.z().signum() < 0 || it.z().compareTo(q) >= 0) return false;

            BigInteger e = dleqChallenge(group, contestId, proof.trusteeIdx(), j,
                proof.publicShare(), c1, it.d(), it.a1(), it.a2());
            BigInteger lhs1 = g.modPow(it.z(), p);
            BigInteger rhs1 = it.a1().multiply(proof.publicShare().modPow(e, p)).mod(p);
            BigInteger lhs2 = c1.modPow(it.z(), p);
            BigInteger rhs2 = it.a2().multiply(it.d().modPow(e, p)).mod(p);
            if (!lhs1.equals(rhs1) || !lhs2.equals(rhs2)) return false;
        }
        return true;
    }

    /** Combines verified partial decryptions via Lagrange interpolation in the exponent. */
    public static List<BigInteger> combineAndDecrypt(ElGamalGroup group,
                                                     List<ElGamalCiphertext> ciphertexts,
                                                     List<DecryptionShareProof> shares) {
        if (shares.isEmpty()) throw new IllegalArgumentException("At least one decryption share is required");
        List<Integer> indices = shares.stream().map(DecryptionShareProof::trusteeIdx).toList();
        if (indices.stream().distinct().count() != indices.size()) {
            throw new IllegalArgumentException("Duplicate trustee indices in decryption shares");
        }
        Map<Integer, BigInteger> lambdas = lagrangeCoefficients(group.q(), indices);
        BigInteger p = group.p();

        List<BigInteger> plaintexts = new ArrayList<>(ciphertexts.size());
        for (int j = 0; j < ciphertexts.size(); j++) {
            BigInteger combined = BigInteger.ONE;
            for (DecryptionShareProof share : shares) {
                BigInteger d = share.items().get(j).d();
                BigInteger lambda = lambdas.get(share.trusteeIdx());
                combined = combined.multiply(d.modPow(lambda, p)).mod(p);
            }
            BigInteger m = ciphertexts.get(j).c2().multiply(combined.modInverse(p)).mod(p);
            plaintexts.add(m);
        }
        return plaintexts;
    }

    public static Map<Integer, BigInteger> lagrangeCoefficients(BigInteger q, List<Integer> indices) {
        Map<Integer, BigInteger> out = new LinkedHashMap<>();
        for (int i : indices) {
            BigInteger num = BigInteger.ONE;
            BigInteger den = BigInteger.ONE;
            BigInteger xi = BigInteger.valueOf(i);
            for (int m : indices) {
                if (m == i) continue;
                BigInteger xm = BigInteger.valueOf(m);
                num = num.multiply(xm.negate()).mod(q);
                den = den.multiply(xi.subtract(xm)).mod(q);
            }
            out.put(i, num.multiply(den.modInverse(q)).mod(q));
        }
        return out;
    }

    private static BigInteger dleqChallenge(ElGamalGroup group, UUID contestId, int trusteeIdx, int itemIdx,
                                            BigInteger pubShare, BigInteger c1, BigInteger d,
                                            BigInteger a1, BigInteger a2) {
        return group.hashToScalar("voting-system:dleq:v1",
            contestId.toString(),
            Integer.toString(trusteeIdx),
            Integer.toString(itemIdx),
            pubShare.toString(16),
            c1.toString(16),
            d.toString(16),
            a1.toString(16),
            a2.toString(16));
    }

    private static String matchGroup(String json, String regex, String name) {
        Matcher m = Pattern.compile(regex).matcher(json);
        if (!m.find()) throw new IllegalArgumentException("Missing field: " + name);
        return m.group(1);
    }

    private static String escape(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
