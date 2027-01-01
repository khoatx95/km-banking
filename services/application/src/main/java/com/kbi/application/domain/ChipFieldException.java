package com.kbi.application.domain;

/** The customer tried to change a value that was read from the chip (PRD-001 FR-015). */
public class ChipFieldException extends RuntimeException {
  private static final long serialVersionUID = 1L;

  /** Creates the exception. */
  public ChipFieldException() {
    super("a value read from the chip cannot be changed");
  }
}
