package com.kbi.screening.application.model;

import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/** Who is screened: the values read from the application service, held only while searching. */
public record Applicant(
    String fullName,
    String identityNumber,
    @Nullable LocalDate dateOfBirth,
    @Nullable String nationality) {
  /** Never prints a value. */
  @Override
  public String toString() {
    return "Applicant[]";
  }
}
