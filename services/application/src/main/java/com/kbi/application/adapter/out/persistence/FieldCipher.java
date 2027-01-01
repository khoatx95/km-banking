package com.kbi.application.adapter.out.persistence;

import com.kbi.application.application.port.out.Fingerprints;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * AES-256-GCM for the columns that hold identity data, and the keyed digest of requests (PRD-003
 * FR-004, SAD-003 Encryption of columns). A ciphertext starts with the version of its key, and is
 * bound to the row that holds it.
 */
public class FieldCipher implements Fingerprints {
  private static final int NONCE = 12;
  private static final int TAG_BITS = 128;
  private static final int KEY_BYTES = 32;

  private final Map<Integer, SecretKey> keys;
  private final int active;
  private final SecretKey fingerprintKey;
  private final SecureRandom random = new SecureRandom();

  /**
   * Creates the cipher.
   *
   * @param keys every key version that may still be read, each the Base64 of 256 bits
   * @param active the version new values are written with
   * @param fingerprintKey the key of the request digests, as Base64 of 256 bits
   */
  public FieldCipher(Map<Integer, String> keys, int active, String fingerprintKey) {
    this.keys =
        keys.entrySet().stream()
            .collect(
                Collectors.toUnmodifiableMap(
                    Map.Entry::getKey, entry -> secretKey(entry.getValue(), "AES")));
    this.active = active;
    this.fingerprintKey = secretKey(fingerprintKey, "HmacSHA256");
    if (!this.keys.containsKey(active)) {
      throw new IllegalStateException("there is no encryption key of the active version");
    }
  }

  byte[] encrypt(String value, String row) {
    byte[] nonce = new byte[NONCE];
    random.nextBytes(nonce);
    byte[] sealed =
        run(Cipher.ENCRYPT_MODE, key(active), nonce, row, value.getBytes(StandardCharsets.UTF_8));
    return ByteBuffer.allocate(Integer.BYTES + NONCE + sealed.length)
        .putInt(active)
        .put(nonce)
        .put(sealed)
        .array();
  }

  String decrypt(byte[] stored, String row) {
    ByteBuffer buffer = ByteBuffer.wrap(stored);
    SecretKey key = key(buffer.getInt());
    byte[] nonce = new byte[NONCE];
    buffer.get(nonce);
    byte[] sealed = new byte[buffer.remaining()];
    buffer.get(sealed);
    return new String(run(Cipher.DECRYPT_MODE, key, nonce, row, sealed), StandardCharsets.UTF_8);
  }

  @Override
  public String of(String text) {
    try {
      Mac mac = Mac.getInstance("HmacSHA256");
      mac.init(fingerprintKey);
      return HexFormat.of().formatHex(mac.doFinal(text.getBytes(StandardCharsets.UTF_8)));
    } catch (GeneralSecurityException impossible) {
      throw new IllegalStateException(impossible);
    }
  }

  private static SecretKey secretKey(String base64, String algorithm) {
    byte[] bytes = Base64.getDecoder().decode(base64);
    if (bytes.length != KEY_BYTES) {
      throw new IllegalStateException("an encryption key must have 256 bits");
    }
    return new SecretKeySpec(bytes, algorithm);
  }

  private SecretKey key(int version) {
    return Objects.requireNonNull(keys.get(version), "no key of version " + version);
  }

  private static byte[] run(int mode, SecretKey key, byte[] nonce, String row, byte[] input) {
    try {
      Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(mode, key, new GCMParameterSpec(TAG_BITS, nonce));
      cipher.updateAAD(row.getBytes(StandardCharsets.UTF_8));
      return cipher.doFinal(input);
    } catch (GeneralSecurityException failed) {
      throw new EncryptionException(failed);
    }
  }
}
