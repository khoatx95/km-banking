package com.kbi.document.domain;

/** How far a signing of the terms is. */
public enum SigningState {
  /** The provider waits for the customer. */
  STARTED,
  /** The provider or the customer refused. */
  DECLINED,
  /** The customer signed; the signed file is not stored yet. */
  CONFIRMED,
  /** The signed terms and their evidence are stored. */
  SIGNED,
  /** The signed terms no longer count, because the application was compensated. */
  VOIDED
}
