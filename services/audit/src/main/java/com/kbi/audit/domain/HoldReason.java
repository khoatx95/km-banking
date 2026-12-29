package com.kbi.audit.domain;

/** Why a hold changes; a code, so that no personal data enters the request. */
public enum HoldReason {
  COURT_ORDER,
  REGULATOR_REQUEST,
  DISPUTE,
  FRAUD_INVESTIGATION,
  MATTER_CLOSED
}
