package com.kbi.identity.application.port.out;

/** Checks signatures of device keys. */
public interface DeviceSignatures {
  /** Whether the text is a public key that signatures can be checked with. */
  boolean isKey(String deviceKey);

  /** Whether the signature over the challenge is from the key. */
  boolean verify(String deviceKey, String challenge, String signature);
}
