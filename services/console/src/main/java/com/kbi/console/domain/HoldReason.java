package com.kbi.console.domain;

/** The reason codes of audit for a legal hold; none is free text. */
public enum HoldReason {
  COURT_ORDER,
  REGULATOR_REQUEST,
  DISPUTE,
  FRAUD_INVESTIGATION,
  MATTER_CLOSED
}
