package com.kbi.notification.domain;

/** Why a request is refused. */
public enum Refusal {
  /** No such resource, or not the caller's. */
  UNKNOWN,
  /** A dependency cannot be used now. */
  UNAVAILABLE,
  /** A dependency may have acted. */
  OUTCOME_UNKNOWN
}
