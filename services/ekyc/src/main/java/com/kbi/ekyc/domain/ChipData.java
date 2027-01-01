package com.kbi.ekyc.domain;

import java.time.LocalDate;

/**
 * What the app read from the chip of the ID card (DEC-030). The security object is what the
 * national identity system verifies.
 *
 * @param documentNumber the number of the card
 * @param identityNumber the number of the citizen
 * @param fullName the name
 * @param dateOfBirth the day of birth
 * @param sex F, M or X
 * @param nationality ISO 3166-1 alpha-3
 * @param permanentAddress the registered address
 * @param dateOfExpiry the last day on which the card is valid
 * @param securityObject the signed security object of the chip
 */
public record ChipData(
    String documentNumber,
    String identityNumber,
    String fullName,
    LocalDate dateOfBirth,
    String sex,
    String nationality,
    String permanentAddress,
    LocalDate dateOfExpiry,
    String securityObject) {
  /** Never prints the data of a person. */
  @Override
  public String toString() {
    return "ChipData[redacted]";
  }
}
