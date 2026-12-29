package com.kbi.document.application.port.out;

/** Authenticated encryption of one file under the data key of its application. */
public interface FileCipher {
  /** The nonce and the encrypted content, bound to the context. */
  byte[] encrypt(byte[] key, String context, byte[] content);

  /** The content; fails when the bytes or the context are not those it was encrypted with. */
  byte[] decrypt(byte[] key, String context, byte[] sealed);
}
