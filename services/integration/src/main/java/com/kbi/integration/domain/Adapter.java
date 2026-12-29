package com.kbi.integration.domain;

/** The outside systems, each behind its own adapter (PRD-002 Adapters and limits). */
public enum Adapter {
  NATIONAL_ID("national-id"),
  EKYC_VENDOR("ekyc-vendor"),
  WATCHLIST("watchlist"),
  TELCO("telco"),
  CORE_BANKING("core-banking"),
  E_SIGNATURE("e-signature"),
  PUSH("push"),
  EMAIL("email");

  private final String id;

  Adapter(String id) {
    this.id = id;
  }

  /** The name used in settings, metrics, events and provider paths. */
  public String id() {
    return id;
  }
}
