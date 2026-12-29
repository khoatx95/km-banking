package com.kbi.application.application.model;

/** A cursor that no page returned. */
public class InvalidCursorException extends RuntimeException {
  private static final long serialVersionUID = 1L;

  /** Creates the exception. */
  public InvalidCursorException(Throwable cause) {
    super("the cursor cannot be read", cause);
  }
}
