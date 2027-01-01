package com.kbi.screening.domain;

/** Why a request is refused. */
public enum Refusal {
  /** There is nothing under that identifier. */
  UNKNOWN,
  /** The person who proposed a blocklist may not approve it (SAD-001 Versioned policies). */
  SAME_PERSON,
  /** The blocklist import is not the one that waits for approval. */
  NOT_PENDING,
  /** The ID names an import of another person or with other numbers. */
  OTHER_CONTENT,
  /** The approver's copy of a blocklist holds other numbers than the proposal. */
  COPY_DIFFERS,
  /** Another service or the database cannot be used now. */
  UNAVAILABLE
}
