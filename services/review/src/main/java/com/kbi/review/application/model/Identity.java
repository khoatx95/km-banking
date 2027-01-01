package com.kbi.review.application.model;

/** The masked values of an applicant, as the chip of their card holds them. */
public record Identity(String identityNumber, String fullName, String dateOfBirth) {
  /** Never prints the values. */
  @Override
  public String toString() {
    return "Identity[hidden]";
  }
}
