package com.kbi.application.domain;

/** What a customer consents to. */
public enum ConsentPurpose {
  /** Keeping and using the data the customer enters. */
  DATA_PROCESSING,
  /** Reading the ID card: images, chip data and printed text. */
  IDENTITY_DOCUMENT,
  /** Face images and liveness. */
  BIOMETRIC,
  /** Asking the national identity service. */
  NATIONAL_ID_DATA,
  /** Processing images and chip data for one recovery of credentials (PRD-005 FR-010). */
  RECOVERY
}
