package com.kbi.console.adapter.out.persistence;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Protects what the database holds: a secret is stored encrypted with AES-256-GCM, bound to its
 * row, and the value that finds a row only as its hash (SAD-004).
 */
public class ColumnCipher {
  private static final int KEY_BYTES = 32;
  private static final int IV_BYTES = 12;
  private static final int TAG_BITS = 128;

  private final SecretKeySpec key;
  private final SecureRandom random = new SecureRandom();

  /** Creates the cipher from the Base64 of 32 key bytes. */
  public ColumnCipher(String base64Key) {
    byte[] bytes = Base64.getDecoder().decode(base64Key);
    if (bytes.length != KEY_BYTES) {
      throw new IllegalArgumentException("the session key is not 32 bytes");
    }
    this.key = new SecretKeySpec(bytes, "AES");
  }

  /** The value encrypted for the row. */
  byte[] seal(String plain, byte[] row) {
    byte[] iv = new byte[IV_BYTES];
    random.nextBytes(iv);
    byte[] sealed = run(Cipher.ENCRYPT_MODE, iv, plain.getBytes(StandardCharsets.UTF_8), row);
    byte[] joined = Arrays.copyOf(iv, IV_BYTES + sealed.length);
    System.arraycopy(sealed, 0, joined, IV_BYTES, sealed.length);
    return joined;
  }

  /** The value of the row; fails for a value of another row or a changed one. */
  String open(byte[] stored, byte[] row) {
    byte[] plain =
        run(
            Cipher.DECRYPT_MODE,
            Arrays.copyOf(stored, IV_BYTES),
            Arrays.copyOfRange(stored, IV_BYTES, stored.length),
            row);
    return new String(plain, StandardCharsets.UTF_8);
  }

  /** The SHA-256 of a value that nobody can guess, so the value itself is never stored. */
  static byte[] hash(String value) {
    try {
      return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
    } catch (NoSuchAlgorithmException missing) {
      throw new IllegalStateException("SHA-256 is part of every Java platform", missing);
    }
  }

  private byte[] run(int mode, byte[] iv, byte[] input, byte[] row) {
    try {
      Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(mode, key, new GCMParameterSpec(TAG_BITS, iv));
      cipher.updateAAD(row);
      return cipher.doFinal(input);
    } catch (GeneralSecurityException failed) {
      throw new IllegalStateException("a column could not be processed", failed);
    }
  }
}
