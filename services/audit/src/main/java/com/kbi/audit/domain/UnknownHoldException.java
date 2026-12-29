package com.kbi.audit.domain;

/** No legal hold request has this identifier. */
public class UnknownHoldException extends RuntimeException {
  private static final long serialVersionUID = 1L;

  /** Creates the exception. */
  public UnknownHoldException() {
    super("no legal hold request has this identifier");
  }
}
