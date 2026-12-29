package com.kbi.audit.domain;

/** The request contradicts one that already exists. */
public class HoldConflictException extends RuntimeException {
  private static final long serialVersionUID = 1L;

  /** Creates the exception. */
  public HoldConflictException(String message) {
    super(message);
  }

  /** Creates the exception. */
  public HoldConflictException(String message, Throwable cause) {
    super(message, cause);
  }
}
