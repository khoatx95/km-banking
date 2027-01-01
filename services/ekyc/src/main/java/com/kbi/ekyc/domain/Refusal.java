package com.kbi.ekyc.domain;

/** Why a request is refused. */
public enum Refusal {
  /** There is nothing under that identifier. */
  UNKNOWN,
  /** The other service refused the data itself: the same request cannot succeed. */
  UNREADABLE,
  /** Another service or the database cannot be used now. */
  UNAVAILABLE
}
