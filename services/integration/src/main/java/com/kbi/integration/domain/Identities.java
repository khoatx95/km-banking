package com.kbi.integration.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/** The data of the national ID capability. */
public final class Identities {
  private Identities() {}

  /** The signed data read from the chip of the ID card, as Base64. */
  public record Chip(String documentNumber, String securityObject) {}

  /** The signed hash of one data group of the chip, in lower-case hexadecimal. */
  public record DataGroupHash(int number, String hash) {
    /** An answer without one of these is broken. */
    public DataGroupHash {
      Objects.requireNonNull(hash, "hash");
    }
  }

  /**
   * Whether the security object of the chip is authentic, how it was checked and when. An authentic
   * one also names its hash algorithm and the signed hash of each data group, so that the caller
   * can tell whether the data groups it holds are unchanged.
   */
  public record ChipVerification(
      boolean authentic,
      String method,
      Instant checkedAt,
      @Nullable String hashAlgorithm,
      @Nullable List<DataGroupHash> dataGroups) {
    /** An answer without one of these is broken. */
    public ChipVerification {
      Objects.requireNonNull(method, "method");
      Objects.requireNonNull(checkedAt, "checkedAt");
      if (authentic) {
        Objects.requireNonNull(hashAlgorithm, "hashAlgorithm");
        Objects.requireNonNull(dataGroups, "dataGroups");
      }
      dataGroups = dataGroups == null ? null : List.copyOf(dataGroups);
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
