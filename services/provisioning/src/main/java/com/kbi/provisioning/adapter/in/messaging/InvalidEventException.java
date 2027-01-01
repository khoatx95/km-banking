package com.kbi.provisioning.adapter.in.messaging;

/** An event that breaks its contract: it goes to the dead letters without a retry. */
public class InvalidEventException extends RuntimeException {
  private static final long serialVersionUID = 1L;

  InvalidEventException(String message) {
    super(message);
  }

  InvalidEventException(String message, Throwable cause) {
    super(message, cause);
  }
}
