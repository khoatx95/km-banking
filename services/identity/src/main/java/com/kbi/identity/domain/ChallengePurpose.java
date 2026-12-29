package com.kbi.identity.domain;

/** What a challenge may be signed for. */
public enum ChallengePurpose {
  /** A step token, signed with the device key. */
  STEP_TOKEN,
  /** A passkey registration, signed by the new passkey. */
  PASSKEY
}
