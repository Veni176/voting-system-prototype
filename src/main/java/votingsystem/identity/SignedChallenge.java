package votingsystem.identity;

import java.util.List;

/**
 * What the voter's eID hands back: a signature, and the certificate chain that
 * proves whose key made it (end-entity certificate first, root excluded).
 * Both are DER bytes, exactly as a card or provider SDK produces them.
 */
public record SignedChallenge(byte[] signature, List<byte[]> certificateChain) { }
