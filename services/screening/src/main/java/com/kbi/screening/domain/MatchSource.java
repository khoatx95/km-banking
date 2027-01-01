package com.kbi.screening.domain;

/** Where a possible match comes from, and the neutral reason code it gives. */
public enum MatchSource {
  /** Sanctions and politically exposed persons of the watchlist provider. */
  WATCHLIST("watchlist-match"),
  /** The bank's own blocklist. */
  BLOCKLIST("blocklist-match"),
  /** A customer of the bank with the same identity number (PRD-001 FR-027). */
  EXISTING_CUSTOMER("existing-customer"),
  /** Another open application with the same identity number (PRD-001 FR-027). */
  OPEN_APPLICATION("open-application");

  private final String reasonCode;

  MatchSource(String reasonCode) {
    this.reasonCode = reasonCode;
  }

  /** The code that the result event and the check carry. */
  public String reasonCode() {
    return reasonCode;
  }
}
