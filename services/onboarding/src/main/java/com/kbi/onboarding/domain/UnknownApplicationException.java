package com.kbi.onboarding.domain;

/** No such application, or one that the caller does not own. */
public class UnknownApplicationException extends RuntimeException {
  private static final long serialVersionUID = 1L;

  /** Creates the exception. */
  public UnknownApplicationException() {
    super("no such application");
  }
}
