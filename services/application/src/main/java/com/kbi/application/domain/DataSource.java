package com.kbi.application.domain;

/** Where a value of the customer data comes from (PRD-001 FR-013). */
public enum DataSource {
  /** Read from the chip of the ID card. */
  CHIP,
  /** Read from the printed text of the ID card. */
  OCR,
  /** Entered by the customer. */
  CUSTOMER;

  /** The consent without which no value of this source is accepted (PRD-001 FR-014). */
  public ConsentPurpose requiredConsent() {
    return this == CUSTOMER ? ConsentPurpose.DATA_PROCESSING : ConsentPurpose.IDENTITY_DOCUMENT;
  }
}
