package com.kbi.integration.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;

/** The data of the national ID capability. */
public final class Identities {
  private Identities() {}

  /** The signed data read from the chip of the ID card, as Base64. */
  public record Chip(String documentNumber, String securityObject) {}

  /** Whether the chip data is authentic, how it was checked and when. */
  public record ChipVerification(boolean authentic, String method, Instant checkedAt) {
    /** An answer without one of these is broken. */
    public ChipVerification {
      Objects.requireNonNull(method, "method");
      Objects.requireNonNull(checkedAt, "checkedAt");
    }
  }

  /** A request for the data held about a person, with the recorded consent. */
  public record IdentityRequest(String identityNumber, String consentReference) {}

  /** The data held about a person. */
  public record Identity(String fullName, LocalDate dateOfBirth, String nationality) {
    /** An answer without one of these is broken. */
    public Identity {
      Objects.requireNonNull(fullName, "fullName");
      Objects.requireNonNull(dateOfBirth, "dateOfBirth");
      Objects.requireNonNull(nationality, "nationality");
    }
  }
}
