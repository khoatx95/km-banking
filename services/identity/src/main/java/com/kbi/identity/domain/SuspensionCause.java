package com.kbi.identity.domain;

/** Why credentials do not work. Each cause is independent of the others (SAD-005 Data). */
public enum SuspensionCause {
  /** The customer asked for it. */
  CUSTOMER,
  /** A person in support did it for the customer. */
  SUPPORT,
  /** A recovery waits for its replacement. */
  RECOVERY
}
