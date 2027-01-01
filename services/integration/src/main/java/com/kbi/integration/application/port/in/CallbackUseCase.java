package com.kbi.integration.application.port.in;

/** Results that a provider sends later. */
public interface CallbackUseCase {
  /**
   * Whether the callback carries the provider's signature over its time and body, and the time is
   * close enough to now.
   *
   * @param timestamp seconds since 1970, as the provider sent them
   */
  boolean authentic(String timestamp, byte[] body, String signature);

  /** Counts a callback that was not accepted. */
  void refused(String reason);

  /**
   * Accepts the result of a signing. A repeated callback has no further effect.
   *
   * @param callbackId the provider's identifier of the callback
   * @param signed whether the document was signed
   */
  void signingCompleted(String callbackId, String signingReference, boolean signed);
}
