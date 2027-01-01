package votingsystem.crypto;

import java.math.BigInteger;
import java.util.UUID;

/**
 * ElGamal key generation, ballot encryption, re-encryption, audit verification,
 * and single-key decryption over an {@link ElGamalGroup}.
 */
public final class ElGamal {

    private ElGamal() { }

    public record KeyPair(BigInteger publicKey, BigInteger secretKey) {
        public String publicKeyHex() { return publicKey.toString(16); }
    }

    public record EncryptionResult(ElGamalCiphertext ciphertext, String randomnessHex) { }

    public static KeyPair generateKeyPair(ElGamalGroup group) {
        BigInteger sk = group.randomScalar();
        BigInteger pk = group.g().modPow(sk, group.p());
        return new KeyPair(pk, sk);
    }

    public static BigInteger parsePublicKey(ElGamalGroup group, String publicKeyHex) {
        if (publicKeyHex == null || !publicKeyHex.matches("^[0-9a-fA-F]+$")) {
            throw new IllegalArgumentException("Invalid public key hex");
        }
        BigInteger y = new BigInteger(publicKeyHex, 16);
        if (!group.isNonIdentitySubgroupElement(y)) {
            throw new IllegalArgumentException("Public key is not in the order-q subgroup");
        }
        return y;
    }

    /** Encrypts {@code (tracker, candidateCode)} with fresh randomness and attaches a Schnorr PoK. */
    public static EncryptionResult encrypt(ElGamalGroup group, BigInteger publicKey, UUID contestId,
                                           String tracker, short candidateCode) {
        BigInteger r = group.randomScalar();
        ElGamalCiphertext ct = encryptWithRandomness(group, publicKey, contestId, tracker, candidateCode, r);
        return new EncryptionResult(ct, r.toString(16));
    }

    public static ElGamalCiphertext encryptWithRandomness(ElGamalGroup group, BigInteger publicKey,
                                                          UUID contestId, String tracker,
                                                          short candidateCode, BigInteger r) {
        if (r.signum() <= 0 || r.compareTo(group.q()) >= 0) {
            throw new IllegalArgumentException("Randomness r must be in [1, q - 1]");
        }
        BigInteger m = BallotEncoding.encode(group, tracker, candidateCode);
        BigInteger c1 = group.g().modPow(r, group.p());
        BigInteger c2 = m.multiply(publicKey.modPow(r, group.p())).mod(group.p());
        var pok = ElGamalCiphertext.createPok(group, contestId, c1, c2, r);
        return new ElGamalCiphertext(c1, c2, pok);
    }

    /** Re-encrypts {@code ct} with fresh scalar {@code s}, stripping any voter PoK. */
    public static ElGamalCiphertext reencrypt(ElGamalGroup group, BigInteger publicKey,
                                              ElGamalCiphertext ct, BigInteger s) {
        BigInteger c1 = ct.c1().multiply(group.g().modPow(s, group.p())).mod(group.p());
        BigInteger c2 = ct.c2().multiply(publicKey.modPow(s, group.p())).mod(group.p());
        return new ElGamalCiphertext(c1, c2, null);
    }

    /** Single-key decryption (for testing or 1-of-1 setups; production uses {@link ShamirSecretSharing}). */
    public static BigInteger decrypt(ElGamalGroup group, BigInteger secretKey, ElGamalCiphertext ct) {
        BigInteger shared = ct.c1().modPow(secretKey, group.p());
        return ct.c2().multiply(shared.modInverse(group.p())).mod(group.p());
    }

    /**
     * Verifies a cast-or-audit (Benaloh) reveal: checks the PoK (if present) and confirms
     * that encrypting {@code (tracker, candidateCode)} with {@code randomnessHex} reproduces
     * {@code (c1, c2)} bit-for-bit.
     */
    public static boolean verifyAudit(ElGamalGroup group, BigInteger publicKey, UUID contestId,
                                      byte[] ciphertextBytes, String tracker, short candidateCode,
                                      String randomnessHex) {
        if (randomnessHex == null || !randomnessHex.matches("^[0-9a-fA-F]+$")) return false;
        try {
            BigInteger r = new BigInteger(randomnessHex, 16);
            if (r.signum() <= 0 || r.compareTo(group.q()) >= 0) return false;
            ElGamalCiphertext ct = ElGamalCiphertext.fromBytes(ciphertextBytes);
            if (ct.pok() != null && !ct.verifyWithPok(group, contestId)) return false;

            BigInteger m = BallotEncoding.encode(group, tracker, candidateCode);
            BigInteger expectedC1 = group.g().modPow(r, group.p());
            BigInteger expectedC2 = m.multiply(publicKey.modPow(r, group.p())).mod(group.p());
            return ct.c1().equals(expectedC1) && ct.c2().equals(expectedC2);
        } catch (RuntimeException e) {
            return false;
        }
    }
}
