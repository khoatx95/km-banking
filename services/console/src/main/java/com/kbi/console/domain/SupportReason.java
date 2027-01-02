package com.kbi.console.domain;

/** Why support suspends the credentials of a customer; none is free text (PRD-005 FR-002). */
public enum SupportReason {
  LOST_DEVICE,
  STOLEN_DEVICE,
  SIM_LOST,
  SUSPECTED_FRAUD,
  CUSTOMER_REQUEST
}
