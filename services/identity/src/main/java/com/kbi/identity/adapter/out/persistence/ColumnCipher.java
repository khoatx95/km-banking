package com.kbi.identity.adapter.out.persistence;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * AES-256-GCM of one column (SAD-003 Encryption of columns). The text starts with the key version,
 * and the row's identifier is authenticated with it, so a value cannot be moved to another row.
 */
public class ColumnCipher {
  private static final int IV_BYTES = 12;
  private static final int TAG_BITS = 128;

  private final Map<Integer, SecretKeySpec> keys = new HashMap<>();
  private final int active;
  private final SecureRandom random = new SecureRandom();

  /**
   * Creates the cipher.
   *
   * @param base64Keys the Base64 of 32 key bytes, by key version
   * @param active the version that new values are written with
   */
  public ColumnCipher(Map<Integer, String> base64Keys, int active) {
    base64Keys.forEach((version, encoded) -> {
      byte[] bytes = Base64.getDecoder().decode(encoded);
      if (bytes.length != 32) {
        throw new IllegalArgumentException("column key " + version + " is not 32 bytes");
      }
      keys.put(version, new SecretKeySpec(bytes, "AES"));
    });
    if (!keys.containsKey(active)) {
      throw new IllegalArgumentException("there is no column key of the active version");
    }
    this.active = active;
  }

  String encrypt(String plain, UUID row) {
    byte[] iv = new byte[IV_BYTES];
    random.nextBytes(iv);
    byte[] sealed =
        run(Cipher.ENCRYPT_MODE, key(active), iv, plain.getBytes(StandardCharsets.UTF_8), row);
    byte[] joined = Arrays.copyOf(iv, IV_BYTES + sealed.length);
    System.arraycopy(sealed, 0, joined, IV_BYTES, sealed.length);
    return active + ":" + Base64.getEncoder().encodeToString(joined);
  }

  String decrypt(String stored, UUID row) {
    int colon = stored.indexOf(':');
    byte[] joined = Base64.getDecoder().decode(stored.substring(colon + 1));
    byte[] plain =
        run(
            Cipher.DECRYPT_MODE,
            key(Integer.parseInt(stored.substring(0, colon))),
            Arrays.copyOf(joined, IV_BYTES),
            Arrays.copyOfRange(joined, IV_BYTES, joined.length),
            row);
    return new String(plain, StandardCharsets.UTF_8);
  }

  private SecretKeySpec key(int version) {
    SecretKeySpec key = keys.get(version);
    if (key == null) {
      throw new IllegalStateException("a value has an unknown key version");
    }
    return key;
  }

  private byte[] run(int mode, SecretKeySpec key, byte[] iv, byte[] input, UUID row) {
    try {
      Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(mode, key, new GCMParameterSpec(TAG_BITS, iv));
      cipher.updateAAD(row.toString().getBytes(StandardCharsets.UTF_8));
      return cipher.doFinal(input);
    } catch (GeneralSecurityException failed) {
      throw new IllegalStateException("a column could not be processed", failed);
    }
  }
}
