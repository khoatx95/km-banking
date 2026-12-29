package com.kbi.audit.adapter.in.messaging;

/** The event breaks its contract; trying again cannot help (SAD-003 Consuming). */
public class InvalidEventException extends RuntimeException {
  private static final long serialVersionUID = 1L;

  /** Creates the exception. */
  public InvalidEventException(String message) {
    super(message);
  }

  /** Creates the exception. */
  public InvalidEventException(String message, Throwable cause) {
    super(message, cause);
  }
}
