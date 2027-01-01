package com.kbi.gateway.application.model;

/** What the adapters tell each other about a request. */
public final class ExchangeAttributes {
  /** Set when the body could not be read from the client: not a fault of the routed service. */
  public static final String CLIENT_BODY_FAILED = "kbi.gateway.client-body-failed";

  private ExchangeAttributes() {}
}
