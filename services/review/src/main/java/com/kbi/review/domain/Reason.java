package com.kbi.review.domain;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/**
 * Why an outcome is proposed. A closed list: free text would put names and numbers into events and
 * the audit log (PRD-001 NFR-008).
 */
public enum Reason {
  /** The captures and the data belong to the applicant. */
  IDENTITY_CONFIRMED(Outcome.APPROVE),
  /** The possible match is another person. */
  FALSE_POSITIVE_MATCH(Outcome.APPROVE),
  /** The number is registered to another person for a reason that was checked. */
  NUMBER_OWNER_EXPLAINED(Outcome.APPROVE),
  /** The applicant is the person on the list. */
  SANCTIONS_MATCH_CONFIRMED(Outcome.REJECT),
  /** The captures or the data do not show that the applicant is who they claim to be. */
  IDENTITY_NOT_CONFIRMED(Outcome.REJECT),
  /** The application looks forged or made for someone else. */
  SUSPECTED_FRAUD(Outcome.REJECT),
  /** A capture cannot be read. */
  IMAGE_UNREADABLE(Outcome.MORE_INFORMATION),
  /** The data contradicts itself. */
  INFORMATION_INCONSISTENT(Outcome.MORE_INFORMATION);

  private final Outcome outcome;

  Reason(Outcome outcome) {
    this.outcome = outcome;
  }

  /** The outcome that the reason is a reason for. */
  public Outcome outcome() {
    return outcome;
  }

  /** The code used in the API and in events, such as {@code identity-confirmed}. */
  public String code() {
    return name().toLowerCase(Locale.ROOT).replace('_', '-');
  }

  /** The reason of the code, when there is one. */
  public static Optional<Reason> of(String code) {
    return Arrays.stream(values()).filter(reason -> reason.code().equals(code)).findFirst();
  }
}
