package com.kbi.console.application.model;

/**
 * The identity number of a case, opened on purpose by its holder, with the name and birth date.
 *
 * @param identityNumber the whole number
 * @param fullName the name
 * @param dateOfBirth the birth date
 */
public record Identity(String identityNumber, String fullName, String dateOfBirth) {
  /** Never prints the data of a person. */
  @Override
  public String toString() {
    return "Identity[redacted]";
  }
}
