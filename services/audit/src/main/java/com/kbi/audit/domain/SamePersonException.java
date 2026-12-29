package com.kbi.audit.domain;

/** The person who requested a change tried to confirm it. */
public class SamePersonException extends RuntimeException {
  private static final long serialVersionUID = 1L;

  /** Creates the exception. */
  public SamePersonException() {
    super("a second person has to confirm the request");
  }
}
