package com.kbi.console.domain;

/** The states in which audit lists legal hold requests (PRD-004 FR-022). */
public enum HoldStatus {
  PENDING_CONFIRMATION("Waiting for confirmation"),
  PENDING_SERVICES("Waiting for the services"),
  IN_EFFECT("In effect");

  private final String label;

  HoldStatus(String label) {
    this.label = label;
  }

  /** The words shown on the page. */
  public String label() {
    return label;
  }
}
