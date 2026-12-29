package com.kbi.document.adapter.out.crypto;

import com.kbi.document.application.port.out.FileCipher;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * AES-256-GCM with a random nonce for each file. The nonce goes before the ciphertext, so that an
 * object is read with nothing but its key and its context (SAD-003 Files).
 */
public class AesFileCipher implements FileCipher {
  private static final int NONCE = 12;
  private static final int TAG_BITS = 128;
  private static final SecureRandom RANDOM = new SecureRandom();

  @Override
  public byte[] encrypt(byte[] key, String context, byte[] content) {
    byte[] nonce = new byte[NONCE];
    RANDOM.nextBytes(nonce);
    byte[] encrypted = run(Cipher.ENCRYPT_MODE, key, nonce, context, content);
    byte[] sealed = Arrays.copyOf(nonce, NONCE + encrypted.length);
    System.arraycopy(encrypted, 0, sealed, NONCE, encrypted.length);
    return sealed;
  }

  @Override
  public byte[] decrypt(byte[] key, String context, byte[] sealed) {
    if (sealed.length <= NONCE) {
      throw new IllegalStateException("the object is too short to be a file");
    }
    return run(
        Cipher.DECRYPT_MODE,
        key,
        Arrays.copyOf(sealed, NONCE),
        context,
        Arrays.copyOfRange(sealed, NONCE, sealed.length));
  }

  private static byte[] run(int mode, byte[] key, byte[] nonce, String context, byte[] input) {
    try {
      Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
      cipher.init(mode, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG_BITS, nonce));
      cipher.updateAAD(context.getBytes(StandardCharsets.UTF_8));
      return cipher.doFinal(input);
    } catch (GeneralSecurityException changed) {
      throw new IllegalStateException("the file cannot be read or written", changed);
    }
  }
}
