package com.kbi.provisioning.domain;

import java.time.LocalDate;

/**
 * Who the customer record is for, read from the application service when it is needed and never
 * stored here.
 *
 * @param fullName the name
 * @param dateOfBirth the date of birth
 * @param identityNumber the national identity number
 * @param address the permanent address
 */
public record Applicant(
    String fullName, LocalDate dateOfBirth, String identityNumber, String address) {
  /** Never prints data of a person. */
  @Override
  public String toString() {
    return "Applicant[]";
  }
}
