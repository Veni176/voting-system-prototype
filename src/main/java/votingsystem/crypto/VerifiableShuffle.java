package votingsystem.crypto;

import java.math.BigInteger;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Non-interactive zero-knowledge verifiable re-encryption shuffle proof
 * (Terelius-Wikström commitment-consistent shuffle over {@link ElGamalGroup}).
 *
 * <p>Proves that an output list of ElGamal ciphertexts is a permutation and fresh
 * re-encryption of the input list, without revealing the permutation or any
 * re-encryption randomness — even when {@code N} is small.
 */
public final class VerifiableShuffle {

    private static final SecureRandom RANDOM = new SecureRandom();

    private VerifiableShuffle() { }

    public record ShuffleResult(List<ElGamalCiphertext> outputs, ShuffleProof proof) { }

    public record ShuffleProof(
        int n,
        List<BigInteger> cCommit,
        List<BigInteger> uCommit,
        List<BigInteger> bCommit,
        List<BigInteger> tU,
        List<BigInteger> tB,
        BigInteger tSum,
        BigInteger tFinal,
        BigInteger tC,
        BigInteger tC1,
        BigInteger tC2,
        List<BigInteger> zD,
        List<BigInteger> zT,
        List<BigInteger> zBeta,
        BigInteger zRSum,
        BigInteger zFinal,
        BigInteger zR,
        BigInteger zS
    ) {
        public String toJson() {
            if (n == 0) return "{\"v\":1,\"n\":0}";
            StringBuilder sb = new StringBuilder();
            sb.append("{\"v\":1,\"n\":").append(n);
            appendList(sb, "cCommit", cCommit);
            appendList(sb, "uCommit", uCommit);
            appendList(sb, "bCommit", bCommit);
            appendList(sb, "tU", tU);
            appendList(sb, "tB", tB);
            appendHex(sb, "tSum", tSum);
            appendHex(sb, "tFinal", tFinal);
            appendHex(sb, "tC", tC);
            appendHex(sb, "tC1", tC1);
            appendHex(sb, "tC2", tC2);
            appendList(sb, "zD", zD);
            appendList(sb, "zT", zT);
            appendList(sb, "zBeta", zBeta);
            appendHex(sb, "zRSum", zRSum);
            appendHex(sb, "zFinal", zFinal);
            appendHex(sb, "zR", zR);
            appendHex(sb, "zS", zS);
            sb.append('}');
            return sb.toString();
        }

        public static ShuffleProof fromJson(String json) {
            int n = Integer.parseInt(matchScalar(json, "\"n\"\\s*:\\s*(\\d+)", "n"));
            if (n == 0) {
                return new ShuffleProof(0, List.of(), List.of(), List.of(), List.of(), List.of(),
                    null, null, null, null, null, List.of(), List.of(), List.of(), null, null, null, null);
            }
            return new ShuffleProof(
                n,
                matchList(json, "cCommit"),
                matchList(json, "uCommit"),
                matchList(json, "bCommit"),
                matchList(json, "tU"),
                matchList(json, "tB"),
                matchHex(json, "tSum"),
                matchHex(json, "tFinal"),
                matchHex(json, "tC"),
                matchHex(json, "tC1"),
                matchHex(json, "tC2"),
                matchList(json, "zD"),
                matchList(json, "zT"),
                matchList(json, "zBeta"),
                matchHex(json, "zRSum"),
                matchHex(json, "zFinal"),
                matchHex(json, "zR"),
                matchHex(json, "zS")
            );
        }

        private static void appendHex(StringBuilder sb, String key, BigInteger v) {
            sb.append(",\"").append(key).append("\":\"").append(v.toString(16)).append('"');
        }

        private static void appendList(StringBuilder sb, String key, List<BigInteger> list) {
            sb.append(",\"").append(key).append("\":[");
            for (int i = 0; i < list.size(); i++) {
                if (i > 0) sb.append(',');
                sb.append('"').append(list.get(i).toString(16)).append('"');
            }
            sb.append(']');
        }
    }

    /** Shuffles and re-encrypts {@code inputs}, returning the shuffled list and its NIZK proof. */
    public static ShuffleResult shuffleAndProve(ElGamalGroup group, BigInteger y,
                                                UUID contestId, int stageNo,
                                                List<ElGamalCiphertext> inputs) {
        int n = inputs.size();
        if (n == 0) {
            return new ShuffleResult(List.of(),
                new ShuffleProof(0, List.of(), List.of(), List.of(), List.of(), List.of(),
                    null, null, null, null, null, List.of(), List.of(), List.of(), null, null, null, null));
        }
        BigInteger p = group.p(), q = group.q(), g = group.g();
        List<BigInteger> gens = group.deriveGenerators(contestId, n + 1);
        BigInteger g1 = gens.get(0);
        List<BigInteger> h = gens.subList(1, n + 1);

        // Random permutation pi via Fisher-Yates
        int[] pi = new int[n];
        for (int i = 0; i < n; i++) pi[i] = i;
        for (int i = n - 1; i > 0; i--) {
            int j = RANDOM.nextInt(i + 1);
            int tmp = pi[i];
            pi[i] = pi[j];
            pi[j] = tmp;
        }

        List<BigInteger> s = new ArrayList<>(n);
        List<BigInteger> r = new ArrayList<>(n);
        List<ElGamalCiphertext> outputs = new ArrayList<>(n);
        List<BigInteger> cCommit = new ArrayList<>(n);

        for (int k = 0; k < n; k++) {
            BigInteger sk = group.randomScalar();
            BigInteger rk = group.randomScalar();
            s.add(sk);
            r.add(rk);
            outputs.add(ElGamal.reencrypt(group, y, inputs.get(pi[k]), sk));
            cCommit.add(g.modPow(rk, p).multiply(h.get(pi[k])).mod(p));
        }

        String baseCtx = contextString(contestId, stageNo, y, inputs, outputs, cCommit);
        List<BigInteger> u = deriveChallengesU(group, baseCtx, n);

        List<BigInteger> uHat = new ArrayList<>(n);
        List<BigInteger> t = new ArrayList<>(n);
        List<BigInteger> uCommit = new ArrayList<>(n);
        for (int k = 0; k < n; k++) {
            BigInteger uh = u.get(pi[k]);
            BigInteger tk = group.randomScalar();
            uHat.add(uh);
            t.add(tk);
            uCommit.add(g.modPow(tk, p).multiply(g1.modPow(uh, p)).mod(p));
        }

        BigInteger x = deriveChallengeX(group, baseCtx, uCommit);

        List<BigInteger> d = new ArrayList<>(n);
        List<BigInteger> beta = new ArrayList<>(n);
        List<BigInteger> bCommit = new ArrayList<>(n);
        BigInteger prevB = g1;
        BigInteger betaTotal = BigInteger.ZERO;
        for (int k = 0; k < n; k++) {
            BigInteger dk = uHat.get(k).subtract(x).mod(q);
            BigInteger betak = group.randomScalar();
            d.add(dk);
            beta.add(betak);
            BigInteger bk = prevB.modPow(dk, p).multiply(g.modPow(betak, p)).mod(p);
            bCommit.add(bk);
            betaTotal = betaTotal.multiply(dk).add(betak).mod(q);
            prevB = bk;
        }

        BigInteger rSum = BigInteger.ZERO;
        BigInteger bigR = BigInteger.ZERO;
        BigInteger bigS = BigInteger.ZERO;
        for (int k = 0; k < n; k++) {
            rSum = rSum.add(r.get(k)).mod(q);
            bigR = bigR.add(r.get(k).multiply(uHat.get(k))).mod(q);
            bigS = bigS.add(s.get(k).multiply(uHat.get(k))).mod(q);
        }

        List<BigInteger> wD = new ArrayList<>(n);
        List<BigInteger> wT = new ArrayList<>(n);
        List<BigInteger> wBeta = new ArrayList<>(n);
        List<BigInteger> tU = new ArrayList<>(n);
        List<BigInteger> tB = new ArrayList<>(n);

        BigInteger wRSum = group.randomScalar();
        BigInteger wFinal = group.randomScalar();
        BigInteger wR = group.randomScalar();
        BigInteger wS = group.randomScalar();

        BigInteger tC = g.modPow(negMod(wR, q), p);
        BigInteger tC1 = g.modPow(negMod(wS, q), p);
        BigInteger tC2 = y.modPow(negMod(wS, q), p);

        prevB = g1;
        for (int k = 0; k < n; k++) {
            BigInteger wdk = group.randomScalar();
            BigInteger wtk = group.randomScalar();
            BigInteger wbk = group.randomScalar();
            wD.add(wdk);
            wT.add(wtk);
            wBeta.add(wbk);

            tU.add(g.modPow(wtk, p).multiply(g1.modPow(wdk, p)).mod(p));
            tB.add(prevB.modPow(wdk, p).multiply(g.modPow(wbk, p)).mod(p));
            prevB = bCommit.get(k);

            tC = tC.multiply(cCommit.get(k).modPow(wdk, p)).mod(p);
            tC1 = tC1.multiply(outputs.get(k).c1().modPow(wdk, p)).mod(p);
            tC2 = tC2.multiply(outputs.get(k).c2().modPow(wdk, p)).mod(p);
        }

        BigInteger tSum = g.modPow(wRSum, p);
        BigInteger tFinal = g.modPow(wFinal, p);

        BigInteger e = deriveChallengeE(group, baseCtx, uCommit, x, bCommit, tU, tB, tSum, tFinal, tC, tC1, tC2);

        List<BigInteger> zD = new ArrayList<>(n);
        List<BigInteger> zT = new ArrayList<>(n);
        List<BigInteger> zBeta = new ArrayList<>(n);
        for (int k = 0; k < n; k++) {
            zD.add(wD.get(k).add(e.multiply(d.get(k))).mod(q));
            zT.add(wT.get(k).add(e.multiply(t.get(k))).mod(q));
            zBeta.add(wBeta.get(k).add(e.multiply(beta.get(k))).mod(q));
        }
        BigInteger zRSum = wRSum.add(e.multiply(rSum)).mod(q);
        BigInteger zFinal = wFinal.add(e.multiply(betaTotal)).mod(q);
        BigInteger zR = wR.add(e.multiply(bigR)).mod(q);
        BigInteger zS = wS.add(e.multiply(bigS)).mod(q);

        ShuffleProof proof = new ShuffleProof(n, cCommit, uCommit, bCommit, tU, tB,
            tSum, tFinal, tC, tC1, tC2, zD, zT, zBeta, zRSum, zFinal, zR, zS);
        return new ShuffleResult(outputs, proof);
    }

    /** Verifies a shuffle proof against {@code inputs} and {@code outputs}. */
    public static boolean verify(ElGamalGroup group, BigInteger y,
                                 UUID contestId, int stageNo,
                                 List<ElGamalCiphertext> inputs,
                                 List<ElGamalCiphertext> outputs,
                                 ShuffleProof proof) {
        if (inputs == null || outputs == null || proof == null) return false;
        int n = inputs.size();
        if (outputs.size() != n || proof.n() != n) return false;
        if (n == 0) return true;

        BigInteger p = group.p(), q = group.q(), g = group.g();
        if (!hasSize(proof.cCommit(), n) || !hasSize(proof.uCommit(), n) || !hasSize(proof.bCommit(), n)
            || !hasSize(proof.tU(), n) || !hasSize(proof.tB(), n)
            || !hasSize(proof.zD(), n) || !hasSize(proof.zT(), n) || !hasSize(proof.zBeta(), n)) {
            return false;
        }
        for (ElGamalCiphertext ct : outputs) {
            if (!group.isSubgroupElement(ct.c1()) || !group.isSubgroupElement(ct.c2())) return false;
        }
        for (int k = 0; k < n; k++) {
            if (!group.isSubgroupElement(proof.cCommit().get(k))
                || !group.isSubgroupElement(proof.uCommit().get(k))
                || !group.isSubgroupElement(proof.bCommit().get(k))
                || !group.isSubgroupElement(proof.tU().get(k))
                || !group.isSubgroupElement(proof.tB().get(k))
                || !inScalarRange(proof.zD().get(k), q)
                || !inScalarRange(proof.zT().get(k), q)
                || !inScalarRange(proof.zBeta().get(k), q)) {
                return false;
            }
        }
        if (!group.isSubgroupElement(proof.tSum()) || !group.isSubgroupElement(proof.tFinal())
            || !group.isSubgroupElement(proof.tC()) || !group.isSubgroupElement(proof.tC1())
            || !group.isSubgroupElement(proof.tC2())
            || !inScalarRange(proof.zRSum(), q) || !inScalarRange(proof.zFinal(), q)
            || !inScalarRange(proof.zR(), q) || !inScalarRange(proof.zS(), q)) {
            return false;
        }

        List<BigInteger> gens = group.deriveGenerators(contestId, n + 1);
        BigInteger g1 = gens.get(0);
        List<BigInteger> h = gens.subList(1, n + 1);

        String baseCtx = contextString(contestId, stageNo, y, inputs, outputs, proof.cCommit());
        List<BigInteger> u = deriveChallengesU(group, baseCtx, n);
        BigInteger x = deriveChallengeX(group, baseCtx, proof.uCommit());
        BigInteger e = deriveChallengeE(group, baseCtx, proof.uCommit(), x, proof.bCommit(),
            proof.tU(), proof.tB(), proof.tSum(), proof.tFinal(), proof.tC(), proof.tC1(), proof.tC2());

        // Check U_k and B_k opening relations
        BigInteger g1NegX = g1.modPow(negMod(x, q), p);
        BigInteger prevB = g1;
        for (int k = 0; k < n; k++) {
            BigInteger uTilde = proof.uCommit().get(k).multiply(g1NegX).mod(p);
            BigInteger lhsU = g.modPow(proof.zT().get(k), p)
                .multiply(g1.modPow(proof.zD().get(k), p)).mod(p);
            BigInteger rhsU = proof.tU().get(k).multiply(uTilde.modPow(e, p)).mod(p);
            if (!lhsU.equals(rhsU)) return false;

            BigInteger lhsB = prevB.modPow(proof.zD().get(k), p)
                .multiply(g.modPow(proof.zBeta().get(k), p)).mod(p);
            BigInteger rhsB = proof.tB().get(k).multiply(proof.bCommit().get(k).modPow(e, p)).mod(p);
            if (!lhsB.equals(rhsB)) return false;
            prevB = proof.bCommit().get(k);
        }

        // Check running product polynomial matches prod(u_j - x)
        BigInteger prodU = BigInteger.ONE;
        BigInteger prodH = BigInteger.ONE;
        BigInteger hU = BigInteger.ONE;
        BigInteger c1U = BigInteger.ONE;
        BigInteger c2U = BigInteger.ONE;
        BigInteger prodC = BigInteger.ONE;
        for (int j = 0; j < n; j++) {
            BigInteger uj = u.get(j);
            prodU = prodU.multiply(uj.subtract(x).mod(q)).mod(q);
            prodH = prodH.multiply(h.get(j)).mod(p);
            hU = hU.multiply(h.get(j).modPow(uj, p)).mod(p);
            c1U = c1U.multiply(inputs.get(j).c1().modPow(uj, p)).mod(p);
            c2U = c2U.multiply(inputs.get(j).c2().modPow(uj, p)).mod(p);
            prodC = prodC.multiply(proof.cCommit().get(j)).mod(p);
        }

        BigInteger bFinalTilde = proof.bCommit().get(n - 1)
            .multiply(g1.modPow(negMod(prodU, q), p)).mod(p);
        if (!g.modPow(proof.zFinal(), p)
                .equals(proof.tFinal().multiply(bFinalTilde.modPow(e, p)).mod(p))) {
            return false;
        }

        BigInteger cProdRatio = prodC.multiply(prodH.modInverse(p)).mod(p);
        if (!g.modPow(proof.zRSum(), p)
                .equals(proof.tSum().multiply(cProdRatio.modPow(e, p)).mod(p))) {
            return false;
        }

        // Check permutation-consistent exponentiation of commitments and ciphertexts
        BigInteger ex = e.multiply(x).mod(q);
        BigInteger lhsC = g.modPow(negMod(proof.zR(), q), p);
        BigInteger lhsC1 = g.modPow(negMod(proof.zS(), q), p);
        BigInteger lhsC2 = y.modPow(negMod(proof.zS(), q), p);
        for (int k = 0; k < n; k++) {
            BigInteger zUHat = proof.zD().get(k).add(ex).mod(q);
            lhsC = lhsC.multiply(proof.cCommit().get(k).modPow(zUHat, p)).mod(p);
            lhsC1 = lhsC1.multiply(outputs.get(k).c1().modPow(zUHat, p)).mod(p);
            lhsC2 = lhsC2.multiply(outputs.get(k).c2().modPow(zUHat, p)).mod(p);
        }

        if (!lhsC.equals(proof.tC().multiply(hU.modPow(e, p)).mod(p))) return false;
        if (!lhsC1.equals(proof.tC1().multiply(c1U.modPow(e, p)).mod(p))) return false;
        return lhsC2.equals(proof.tC2().multiply(c2U.modPow(e, p)).mod(p));
    }

    // ---------------------------------------------------------------- helpers

    private static BigInteger negMod(BigInteger v, BigInteger q) {
        BigInteger m = v.mod(q);
        return m.signum() == 0 ? BigInteger.ZERO : q.subtract(m);
    }

    private static boolean hasSize(List<?> list, int n) {
        return list != null && list.size() == n;
    }

    private static boolean inScalarRange(BigInteger v, BigInteger q) {
        return v != null && v.signum() >= 0 && v.compareTo(q) < 0;
    }

    private static String contextString(UUID contestId, int stageNo, BigInteger y,
                                        List<ElGamalCiphertext> inputs,
                                        List<ElGamalCiphertext> outputs,
                                        List<BigInteger> cCommit) {
        StringBuilder sb = new StringBuilder();
        sb.append(contestId).append('|').append(stageNo).append('|').append(y.toString(16));
        for (ElGamalCiphertext ct : inputs) {
            sb.append('|').append(ct.c1().toString(16)).append(':').append(ct.c2().toString(16));
        }
        for (ElGamalCiphertext ct : outputs) {
            sb.append('|').append(ct.c1().toString(16)).append(':').append(ct.c2().toString(16));
        }
        for (BigInteger c : cCommit) sb.append('|').append(c.toString(16));
        return sb.toString();
    }

    private static List<BigInteger> deriveChallengesU(ElGamalGroup group, String baseCtx, int n) {
        List<BigInteger> u = new ArrayList<>(n);
        for (int j = 0; j < n; j++) {
            u.add(group.hashToScalar("voting-system:shuffle-u:v1", baseCtx, Integer.toString(j)));
        }
        return u;
    }

    private static BigInteger deriveChallengeX(ElGamalGroup group, String baseCtx, List<BigInteger> uCommit) {
        return group.hashToScalar("voting-system:shuffle-x:v1", baseCtx, joinHex(uCommit));
    }

    private static BigInteger deriveChallengeE(ElGamalGroup group, String baseCtx, List<BigInteger> uCommit,
                                               BigInteger x, List<BigInteger> bCommit,
                                               List<BigInteger> tU, List<BigInteger> tB,
                                               BigInteger tSum, BigInteger tFinal,
                                               BigInteger tC, BigInteger tC1, BigInteger tC2) {
        return group.hashToScalar("voting-system:shuffle-e:v1",
            baseCtx, joinHex(uCommit), x.toString(16), joinHex(bCommit), joinHex(tU), joinHex(tB),
            tSum.toString(16), tFinal.toString(16), tC.toString(16), tC1.toString(16), tC2.toString(16));
    }

    private static String joinHex(List<BigInteger> list) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(list.get(i).toString(16));
        }
        return sb.toString();
    }

    private static String matchScalar(String json, String regex, String name) {
        Matcher m = Pattern.compile(regex).matcher(json);
        if (!m.find()) throw new IllegalArgumentException("Missing proof field: " + name);
        return m.group(1);
    }

    private static BigInteger matchHex(String json, String key) {
        return new BigInteger(matchScalar(json, "\"" + key + "\"\\s*:\\s*\"([0-9a-fA-F]+)\"", key), 16);
    }

    private static List<BigInteger> matchList(String json, String key) {
        Matcher arr = Pattern.compile("\"" + key + "\"\\s*:\\s*\\[([^\\]]*)]").matcher(json);
        if (!arr.find()) throw new IllegalArgumentException("Missing proof list: " + key);
        List<BigInteger> out = new ArrayList<>();
        Matcher hex = Pattern.compile("\"([0-9a-fA-F]+)\"").matcher(arr.group(1));
        while (hex.find()) out.add(new BigInteger(hex.group(1), 16));
        return out;
    }
}
