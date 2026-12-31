package com.kbi.audit.domain;

/** How far a request for a legal hold has come (SAD-003). */
public enum HoldStatus {
  /** It waits for a second person. */
  PENDING_CONFIRMATION,
  /** Confirmed, and not yet applied by every service. */
  PENDING_SERVICES,
  /** Every service has applied it. */
  IN_EFFECT
}
