package com.kbi.notification.domain;

/** How one try to send ended. */
public enum SendResult {
  /** The provider accepted the message; that is not delivery (PRD-002 FR-024). */
  SENT,
  /** The provider did not get it; the same reference may be sent again. */
  UNAVAILABLE,
  /** The provider may have got it. */
  UNKNOWN_OUTCOME,
  /** The provider refused it. */
  REFUSED,
  /** There is nothing to send it to. */
  NO_TARGET
}
