package com.kbi.application.domain;

/** Data was offered without the consent it needs (PRD-001 FR-014). */
public class MissingConsentException extends RuntimeException {
  private static final long serialVersionUID = 1L;

  /** Creates the exception for the purpose. */
  public MissingConsentException(ConsentPurpose purpose) {
    super("no consent for " + purpose);
  }
}
