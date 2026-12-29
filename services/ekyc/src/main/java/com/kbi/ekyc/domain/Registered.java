package com.kbi.ekyc.domain;

import java.time.LocalDate;

/** What the national identity system holds about an identity number. */
public record Registered(String fullName, LocalDate dateOfBirth) {
  /** Never prints the data of a person. */
  @Override
  public String toString() {
    return "Registered[redacted]";
  }
}
