package com.kbi.application.adapter.out.persistence;

/** A value could not be encrypted, or a stored value was changed or moved. */
public class EncryptionException extends RuntimeException {
  private static final long serialVersionUID = 1L;

  EncryptionException(Throwable cause) {
    super("a column value could not be processed", cause);
  }
}
