package com.kbi.bff.domain;

/** What a customer consents to; each purpose has its own text. */
public enum ConsentPurpose {
  /** Processing the personal data of the application. */
  DATA_PROCESSING,
  /** Reading and storing the identity document. */
  IDENTITY_DOCUMENT,
  /** Comparing the face with the document. */
  BIOMETRIC,
  /** Checking the data with the national population database. */
  NATIONAL_ID_DATA
}
