package com.kbi.identity.application.port.in;

/** An objection of a caller, recorded by support (PRD-005 FR-017). */
public interface SupportObjectionUseCase {
  /** Returns whether an open account has the number. */
  boolean objectByNumber(String phoneNumber, String staff);
}
