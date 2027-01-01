package votingsystem.board;

import votingsystem.crypto.Hashes;

/**
 * The two hash formulas of the bulletin board. They are public: the verifier
 * ({@code static/js/verifier.js}) recomputes them in the browser, so they must
 * stay exactly like this.
 *
 * <pre>
 * receipt_hash = SHA-256(ciphertext bytes)
 * entry_hash   = SHA-256(UTF-8 of prev_hash + "|" + seq + "|" + receipt_hash)
 * </pre>
 * seq is written in decimal; all hashes are lowercase hex.
 */
public final class BoardHash {
    private BoardHash() { }

    public static String receipt(byte[] ciphertext) {
        return Hashes.sha256Hex(ciphertext);
    }

    public static String entry(String prevHash, long seq, String receiptHash) {
        return Hashes.sha256Hex(prevHash + "|" + seq + "|" + receiptHash);
    }
}
