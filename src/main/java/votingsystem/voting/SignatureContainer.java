package votingsystem.voting;

import votingsystem.identity.SignedChallenge;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/**
 * How a ballot's eID signature is stored in {@code signed_ballots.signature}:
 * the signature plus the full certificate chain, so auditors can re-verify it
 * later without asking the provider. Plain text, one item per line:
 *
 * <pre>
 * v1
 * sig:&lt;base64 signature&gt;
 * cert:&lt;base64 DER certificate&gt;   (end-entity first, one line each)
 * </pre>
 *
 * This column is PRIVATE: a certificate names the voter.
 */
public final class SignatureContainer {
    private SignatureContainer() { }

    public static byte[] encode(SignedChallenge s) {
        Base64.Encoder b64 = Base64.getEncoder();
        StringBuilder out = new StringBuilder("v1\n");
        out.append("sig:").append(b64.encodeToString(s.signature())).append('\n');
        for (byte[] c : s.certificateChain()) out.append("cert:").append(b64.encodeToString(c)).append('\n');
        return out.toString().getBytes(StandardCharsets.US_ASCII);
    }

    public static SignedChallenge decode(byte[] stored) {
        String[] lines = new String(stored, StandardCharsets.US_ASCII).split("\n");
        if (lines.length < 2 || !lines[0].equals("v1")) throw new IllegalArgumentException("Unknown container");
        Base64.Decoder b64 = Base64.getDecoder();
        byte[] sig = null;
        List<byte[]> chain = new ArrayList<>();
        for (int i = 1; i < lines.length; i++) {
            if (lines[i].startsWith("sig:")) sig = b64.decode(lines[i].substring(4));
            else if (lines[i].startsWith("cert:")) chain.add(b64.decode(lines[i].substring(5)));
        }
        return new SignedChallenge(sig, chain);
    }
}
