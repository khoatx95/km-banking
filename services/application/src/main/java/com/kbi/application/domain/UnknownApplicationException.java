package com.kbi.application.domain;

/** The application holds nothing here, or its records have been erased. */
public class UnknownApplicationException extends RuntimeException {
  private static final long serialVersionUID = 1L;

  /** Creates the exception. */
  public UnknownApplicationException() {
    super("no records of the application");
  }
}
