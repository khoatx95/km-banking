package com.kbi.audit.application.port.out;

/** A key held by the key service, which never gives it out (DEC-020). */
public interface SigningKey {
  /** The signature over the text, with the key version. */
  String sign(String text);

  /** Whether the signature was made over this text. */
  boolean verify(String text, String signature);
}
