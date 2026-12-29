package com.kbi.integration.domain;

import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/** The data of the core banking capability. */
public final class Banking {
  private Banking() {}

  /** Whom to look for. */
  public record CustomerQuery(String identityNumber) {}

  /** What the core banking system holds under a reference or for a person. */
  public record Records(
      @Nullable String customerReference,
      @Nullable String accountReference,
      @Nullable String accountState,
      @Nullable LocalDate closedOn) {}

  /** A customer record to create. */
  public record NewCustomer(
      String fullName, LocalDate dateOfBirth, String identityNumber, String address) {}

  /** An account to create for a customer. */
  public record NewAccount(String customerReference, String product) {}

  /** The records to close. */
  public record Closure(String customerReference, @Nullable String accountReference) {}
}
