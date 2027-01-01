package com.kbi.bff.domain;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;

/**
 * The terms that the app shows: the text is returned only when it is the one that will be signed
 * (SAD-004 Texts).
 *
 * @param version their version
 * @param digest the SHA-256 of the text
 * @param text the text; its UTF-8 bytes have the digest
 */
public record Terms(String version, String digest, String text) {

  /** The terms, or empty when the text of the version does not have the digest of the reference. */
  public static Optional<Terms> of(TermsReference reference, byte[] content) {
    if (!sha256(content).equals(reference.digest())) {
      return Optional.empty();
    }
    try {
      // The decoder refuses what is not UTF-8, so the text encodes back to the same bytes.
      String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(content)).toString();
      return Optional.of(new Terms(reference.version(), reference.digest(), text));
    } catch (CharacterCodingException unreadable) {
      return Optional.empty();
    }
  }

  /** The SHA-256 of the bytes, in hexadecimal. */
  public static String sha256(byte[] content) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
    } catch (NoSuchAlgorithmException impossible) {
      throw new IllegalStateException("SHA-256 is not available", impossible);
    }
  }
}
