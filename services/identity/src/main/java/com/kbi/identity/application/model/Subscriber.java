package com.kbi.identity.application.model;

/** What the telecom operator is asked about. */
public record Subscriber(String phoneNumber, String identityNumber, String fullName) {
  /** Never prints the personal data. */
  @Override
  public String toString() {
    return "Subscriber[]";
  }
}
