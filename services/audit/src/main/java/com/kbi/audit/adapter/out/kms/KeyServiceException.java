package com.kbi.audit.adapter.out.kms;

/** The key service could not be used. */
public class KeyServiceException extends RuntimeException {
  private static final long serialVersionUID = 1L;

  /** Creates the exception. */
  public KeyServiceException(String message) {
    super(message);
  }

  /** Creates the exception. */
  public KeyServiceException(String message, Throwable cause) {
    super(message, cause);
  }
}
