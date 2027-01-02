package com.kbi.identity.domain;

/** What a challenge may be signed for. */
public enum ChallengePurpose {
  /** A step token, signed with the device key. */
  STEP_TOKEN,
  /** A passkey registration, signed by the new passkey. */
  PASSKEY,
  /** A check of an authentication, signed by the passkey and the device key (PRD-005 FR-022). */
  AUTHENTICATION
}
