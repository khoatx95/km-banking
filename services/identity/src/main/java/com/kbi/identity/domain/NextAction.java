package com.kbi.identity.domain;

/** What the app does next in a recovery; one of the few things it is told (PRD-005 FR-006). */
public enum NextAction {
  REGISTER_PASSKEY,
  GIVE_CONSENT,
  SUBMIT_EVIDENCE,
  WAIT,
  SIGN_IN,
  NONE
}
