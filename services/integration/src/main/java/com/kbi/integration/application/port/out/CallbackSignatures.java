package com.kbi.integration.application.port.out;

/** The signatures of provider callbacks. */
public interface CallbackSignatures {
  /** Whether the signature is that of the content, under the current or the next callback key. */
  boolean matches(byte[] signedContent, String signature);
}
