package com.kbi.application.domain;

/** An idempotency key was used before with another request (PRD-001 FR-004). */
public class KeyReusedException extends RuntimeException {
  private static final long serialVersionUID = 1L;

  /** Creates the exception. */
  public KeyReusedException() {
    super("the idempotency key belongs to another request");
  }
}
