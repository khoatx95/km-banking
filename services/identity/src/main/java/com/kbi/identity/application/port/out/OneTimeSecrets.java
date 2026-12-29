package com.kbi.identity.application.port.out;

/** Random codes and challenges, and the keyed hash of what is only compared. */
public interface OneTimeSecrets {
  /** A new 6-digit code. */
  String code();

  /** A new challenge value. */
  String challenge();

  /** HMAC-SHA-256 of the value with the service's key. */
  String hash(String value);
}
