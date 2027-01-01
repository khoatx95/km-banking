package com.kbi.identity.application.model;

/** The identity number and name the applicant gave. */
public record Identity(String identityNumber, String fullName) {
  /** Never prints the personal data. */
  @Override
  public String toString() {
    return "Identity[]";
  }
}
