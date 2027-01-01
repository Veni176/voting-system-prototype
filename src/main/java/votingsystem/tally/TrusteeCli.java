package votingsystem.tally;

import votingsystem.crypto.ElGamalCiphertext;
import votingsystem.crypto.ElGamalGroup;
import votingsystem.crypto.ShamirSecretSharing;
import votingsystem.crypto.VerifiableShuffle;

import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Offline Trustee CLI for key ceremony, re-encryption shuffles, and partial decryptions.
 *
 * <pre>
 * Usage:
 *   TrusteeCli keygen   &lt;threshold&gt; &lt;trustee1,trustee2,...&gt; &lt;outDir&gt;
 *   TrusteeCli shuffle  &lt;contestId&gt; &lt;stageNo&gt; &lt;publicKeyHex&gt; &lt;inputJson&gt; &lt;outputJson&gt;
 *   TrusteeCli decrypt  &lt;contestId&gt; &lt;shareJson&gt; &lt;mixedJson&gt; &lt;outProofJson&gt;
 * </pre>
 */
public final class TrusteeCli {

    private TrusteeCli() { }

    public static void main(String[] args) throws Exception {
        if (args.length < 1) {
            System.err.println("Commands: keygen | shuffle | decrypt");
            System.exit(1);
        }
        switch (args[0]) {
            case "keygen" -> runKeygen(args);
            case "shuffle" -> runShuffle(args);
            case "decrypt" -> runDecrypt(args);
            default -> throw new IllegalArgumentException("Unknown command: " + args[0]);
        }
    }

    private static void runKeygen(String[] args) throws Exception {
        if (args.length < 4) throw new IllegalArgumentException("keygen <threshold> <namesCsv> <outDir>");
        int threshold = Integer.parseInt(args[1]);
        List<String> names = Arrays.asList(args[2].split(","));
        Path outDir = Path.of(args[3]);
        Files.createDirectories(outDir);

        ElGamalGroup group = ElGamalGroup.STANDARD_2048;
        var ceremony = ShamirSecretSharing.deal(group, threshold, names);
        Files.writeString(outDir.resolve("public-key.json"),
            "{\"group\":" + group.toJson() + ",\"publicKey\":\"" + ceremony.publicKeyHex() + "\"}");
        for (var s : ceremony.shares()) {
            String shareJson = "{\"index\":" + s.index() + ",\"name\":\"" + s.name()
                + "\",\"secretShare\":\"" + s.secretShare().toString(16)
                + "\",\"publicShare\":\"" + s.publicShare().toString(16) + "\"}";
            Files.writeString(outDir.resolve("trustee-" + s.index() + ".json"), shareJson);
        }
        System.out.println("Generated " + names.size() + " shares (threshold " + threshold + ") in " + outDir);
    }

    private static void runShuffle(String[] args) throws Exception {
        if (args.length < 6) throw new IllegalArgumentException("shuffle <contestId> <stageNo> <pkHex> <inJson> <outJson>");
        UUID contestId = UUID.fromString(args[1]);
        int stageNo = Integer.parseInt(args[2]);
        ElGamalGroup group = ElGamalGroup.STANDARD_2048;
        BigInteger pk = new BigInteger(args[3], 16);
        List<ElGamalCiphertext> inputs = parseCiphertextList(Files.readString(Path.of(args[4])));

        var res = VerifiableShuffle.shuffleAndProve(group, pk, contestId, stageNo, inputs);
        StringBuilder out = new StringBuilder("{\"outputs\":[");
        for (int i = 0; i < res.outputs().size(); i++) {
            if (i > 0) out.append(',');
            out.append(res.outputs().get(i).toJson());
        }
        out.append("],\"proof\":").append(res.proof().toJson()).append('}');
        Files.writeString(Path.of(args[5]), out.toString());
        System.out.println("Shuffled " + inputs.size() + " ciphertexts for stage " + stageNo);
    }

    private static void runDecrypt(String[] args) throws Exception {
        if (args.length < 5) throw new IllegalArgumentException("decrypt <contestId> <shareJson> <mixedJson> <outJson>");
        UUID contestId = UUID.fromString(args[1]);
        String shareStr = Files.readString(Path.of(args[2]));
        int idx = Integer.parseInt(extract(shareStr, "\"index\"\\s*:\\s*(\\d+)"));
        String name = extract(shareStr, "\"name\"\\s*:\\s*\"([^\"]+)\"");
        BigInteger sec = new BigInteger(extract(shareStr, "\"secretShare\"\\s*:\\s*\"([0-9a-fA-F]+)\""), 16);
        BigInteger pub = new BigInteger(extract(shareStr, "\"publicShare\"\\s*:\\s*\"([0-9a-fA-F]+)\""), 16);
        var share = new ShamirSecretSharing.TrusteeShare(idx, name, sec, pub);

        List<ElGamalCiphertext> cts = parseCiphertextList(Files.readString(Path.of(args[3])));
        var proof = ShamirSecretSharing.partialDecrypt(ElGamalGroup.STANDARD_2048, contestId, share, cts);
        Files.writeString(Path.of(args[4]), proof.toJson());
        System.out.println("Computed partial decryption for " + cts.size() + " items as " + name);
    }

    private static List<ElGamalCiphertext> parseCiphertextList(String json) {
        List<ElGamalCiphertext> out = new ArrayList<>();
        Matcher m = Pattern.compile("\\{\"v\":1,\"c1\":\"[0-9a-fA-F]+\",\"c2\":\"[0-9a-fA-F]+\"[^}]*}").matcher(json);
        while (m.find()) out.add(ElGamalCiphertext.fromJson(m.group()));
        return out;
    }

    private static String extract(String json, String regex) {
        Matcher m = Pattern.compile(regex).matcher(json);
        if (!m.find()) throw new IllegalArgumentException("Missing field matching " + regex);
        return m.group(1);
    }
}
