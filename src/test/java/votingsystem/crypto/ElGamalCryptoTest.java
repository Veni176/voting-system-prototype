package votingsystem.crypto;

import org.junit.jupiter.api.Test;

import java.math.BigInteger;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Unit tests for ElGamal, BallotEncoding, ShamirSecretSharing, and VerifiableShuffle. */
class ElGamalCryptoTest {

    static final ElGamalGroup FAST_GROUP = ElGamalGroup.generate(256);

    @Test
    void standard2048GroupIsValidSafePrimeSubgroup() {
        ElGamalGroup g = ElGamalGroup.STANDARD_2048;
        assertThat(g.p().bitLength()).isEqualTo(2048);
        assertThat(g.isNonIdentitySubgroupElement(g.g())).isTrue();
        assertThat(ElGamalGroup.fromJson(g.toJson())).isEqualTo(g);
    }

    @Test
    void encodeDecodeRoundTripAndMalformedHandling() {
        String tracker = BallotEncoding.randomTracker();
        assertThat(tracker).matches("^[0-9a-f]{24}$");

        BigInteger m = BallotEncoding.encode(ElGamalGroup.STANDARD_2048, tracker, (short) 42);
        assertThat(ElGamalGroup.STANDARD_2048.isSubgroupElement(m)).isTrue();

        BallotEncoding.Decoded d = BallotEncoding.decode(ElGamalGroup.STANDARD_2048, m);
        assertThat(d.validFormat()).isTrue();
        assertThat(d.tracker()).isEqualTo(tracker);
        assertThat(d.candidateCode()).isEqualTo(42);

        // Random group element without magic bytes decodes safely as invalidFormat=false
        BigInteger garbage = FAST_GROUP.g().modPow(FAST_GROUP.randomScalar(), FAST_GROUP.p());
        BallotEncoding.Decoded bad = BallotEncoding.decode(FAST_GROUP, garbage);
        assertThat(bad.validFormat()).isFalse();
        assertThat(bad.candidateCode()).isEqualTo(-1);
    }

    @Test
    void encryptDecryptPokAndBenalohAuditWorkEndToEnd() {
        ElGamalGroup group = ElGamalGroup.STANDARD_2048;
        ElGamal.KeyPair kp = ElGamal.generateKeyPair(group);
        UUID contestId = UUID.randomUUID();
        String tracker = BallotEncoding.randomTracker();

        ElGamal.EncryptionResult enc = ElGamal.encrypt(group, kp.publicKey(), contestId, tracker, (short) 7);
        byte[] bytes = enc.ciphertext().toBytes();
        ElGamalCiphertext parsed = ElGamalCiphertext.fromBytes(bytes);

        assertThat(parsed.verifyWithPok(group, contestId)).isTrue();
        assertThat(parsed.verifyWithPok(group, UUID.randomUUID())).isFalse(); // bound to contestId

        BigInteger m = ElGamal.decrypt(group, kp.secretKey(), parsed);
        BallotEncoding.Decoded dec = BallotEncoding.decode(group, m);
        assertThat(dec.validFormat()).isTrue();
        assertThat(dec.tracker()).isEqualTo(tracker);
        assertThat(dec.candidateCode()).isEqualTo(7);

        // Audit verification succeeds with exact values and fails if candidate/tracker/randomness altered
        assertThat(ElGamal.verifyAudit(group, kp.publicKey(), contestId, bytes, tracker, (short) 7, enc.randomnessHex()))
            .isTrue();
        assertThat(ElGamal.verifyAudit(group, kp.publicKey(), contestId, bytes, tracker, (short) 8, enc.randomnessHex()))
            .isFalse();
        assertThat(ElGamal.verifyAudit(group, kp.publicKey(), contestId, bytes, BallotEncoding.randomTracker(),
            (short) 7, enc.randomnessHex())).isFalse();
    }

    @Test
    void thresholdKeyCeremonyAndDleqDecryptionWithAnyQuorum() {
        ElGamalGroup group = FAST_GROUP;
        ShamirSecretSharing.KeyCeremony ceremony = ShamirSecretSharing.deal(group, 2, 3);
        for (var share : ceremony.shares()) {
            assertThat(ShamirSecretSharing.verifyShare(group, share, ceremony.commitments())).isTrue();
        }

        UUID contestId = UUID.randomUUID();
        String t1 = BallotEncoding.randomTracker();
        String t2 = BallotEncoding.randomTracker();
        List<ElGamalCiphertext> cts = List.of(
            ElGamal.encrypt(group, ceremony.publicKey(), contestId, t1, (short) 1).ciphertext().withoutProof(),
            ElGamal.encrypt(group, ceremony.publicKey(), contestId, t2, (short) 2).ciphertext().withoutProof());

        // Trustees 1 and 3 participate (2 of 3)
        var s1 = ShamirSecretSharing.partialDecrypt(group, contestId, ceremony.shares().get(0), cts);
        var s3 = ShamirSecretSharing.partialDecrypt(group, contestId, ceremony.shares().get(2), cts);

        // Serialize & parse back (as over HTTP / DB)
        var s1Parsed = ShamirSecretSharing.DecryptionShareProof.fromJson(s1.toJson());
        var s3Parsed = ShamirSecretSharing.DecryptionShareProof.fromJson(s3.toJson());

        assertThat(ShamirSecretSharing.verifyDecryptionShare(
            group, contestId, ceremony.shares().get(0).publicShare(), cts, s1Parsed)).isTrue();
        assertThat(ShamirSecretSharing.verifyDecryptionShare(
            group, contestId, ceremony.shares().get(2).publicShare(), cts, s3Parsed)).isTrue();
        // Wrong contest fails DLEQ verification
        assertThat(ShamirSecretSharing.verifyDecryptionShare(
            group, UUID.randomUUID(), ceremony.shares().get(0).publicShare(), cts, s1Parsed)).isFalse();

        List<BigInteger> plaintexts = ShamirSecretSharing.combineAndDecrypt(group, cts, List.of(s1Parsed, s3Parsed));
        assertThat(BallotEncoding.decode(group, plaintexts.get(0)).tracker()).isEqualTo(t1);
        assertThat(BallotEncoding.decode(group, plaintexts.get(0)).candidateCode()).isEqualTo(1);
        assertThat(BallotEncoding.decode(group, plaintexts.get(1)).tracker()).isEqualTo(t2);
        assertThat(BallotEncoding.decode(group, plaintexts.get(1)).candidateCode()).isEqualTo(2);
    }

    @Test
    void verifiableShuffleWorksAndRejectsTampering() {
        ElGamalGroup group = FAST_GROUP;
        ElGamal.KeyPair kp = ElGamal.generateKeyPair(group);
        UUID contestId = UUID.randomUUID();

        // Empty list
        var empty = VerifiableShuffle.shuffleAndProve(group, kp.publicKey(), contestId, 1, List.of());
        assertThat(VerifiableShuffle.verify(group, kp.publicKey(), contestId, 1,
            List.of(), empty.outputs(), empty.proof())).isTrue();

        // Single ballot and multi-ballot shuffles across 3 stages
        List<String> trackers = List.of(
            BallotEncoding.randomTracker(),
            BallotEncoding.randomTracker(),
            BallotEncoding.randomTracker(),
            BallotEncoding.randomTracker());
        List<ElGamalCiphertext> stage0 = trackers.stream()
            .map(tr -> ElGamal.encrypt(group, kp.publicKey(), contestId, tr, (short) 3).ciphertext().withoutProof())
            .toList();

        var r1 = VerifiableShuffle.shuffleAndProve(group, kp.publicKey(), contestId, 1, stage0);
        var proof1 = VerifiableShuffle.ShuffleProof.fromJson(r1.proof().toJson());
        assertThat(VerifiableShuffle.verify(group, kp.publicKey(), contestId, 1, stage0, r1.outputs(), proof1))
            .isTrue();

        var r2 = VerifiableShuffle.shuffleAndProve(group, kp.publicKey(), contestId, 2, r1.outputs());
        assertThat(VerifiableShuffle.verify(group, kp.publicKey(), contestId, 2, r1.outputs(), r2.outputs(), r2.proof()))
            .isTrue();

        // Tampering: wrong stageNo, modified output ciphertext, or dropped item
        assertThat(VerifiableShuffle.verify(group, kp.publicKey(), contestId, 99, stage0, r1.outputs(), proof1))
            .isFalse();

        List<ElGamalCiphertext> tampered = List.of(
            r1.outputs().get(0),
            ElGamal.reencrypt(group, kp.publicKey(), r1.outputs().get(1), group.randomScalar()),
            r1.outputs().get(2),
            r1.outputs().get(3));
        assertThat(VerifiableShuffle.verify(group, kp.publicKey(), contestId, 1, stage0, tampered, proof1))
            .isFalse();

        // All trackers survive decryption after multi-stage shuffle
        List<String> decryptedTrackers = r2.outputs().stream()
            .map(ct -> BallotEncoding.decode(group, ElGamal.decrypt(group, kp.secretKey(), ct)).tracker())
            .toList();
        assertThat(decryptedTrackers).containsExactlyInAnyOrderElementsOf(trackers);
    }
}
