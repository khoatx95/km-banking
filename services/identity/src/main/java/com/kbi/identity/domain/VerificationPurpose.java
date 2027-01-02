package com.kbi.identity.domain;

/** What a verified phone number may be used for; a verification serves one of them only. */
public enum VerificationPurpose {
  /** To start an onboarding application (PRD-001 FR-016). */
  ONBOARDING,
  /** To suspend credentials or to recover them (PRD-005 FR-001, FR-005). */
  RECOVERY
}
