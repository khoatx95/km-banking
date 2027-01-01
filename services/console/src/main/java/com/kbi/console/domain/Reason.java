package com.kbi.console.domain;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/** The reasons of review's list; each belongs to one outcome (PRD-004 FR-017). */
public enum Reason {
  IDENTITY_CONFIRMED(Outcome.APPROVE, "The captures and the data belong to the applicant"),
  FALSE_POSITIVE_MATCH(Outcome.APPROVE, "The possible match is another person"),
  NUMBER_OWNER_EXPLAINED(
      Outcome.APPROVE, "The number is registered to another person for a checked reason"),
  SANCTIONS_MATCH_CONFIRMED(Outcome.REJECT, "The applicant is the person on the list"),
  IDENTITY_NOT_CONFIRMED(Outcome.REJECT, "The applicant is not shown to be who they claim to be"),
  SUSPECTED_FRAUD(Outcome.REJECT, "The application looks forged or made for someone else"),
  IMAGE_UNREADABLE(Outcome.MORE_INFORMATION, "A capture cannot be read"),
  INFORMATION_INCONSISTENT(Outcome.MORE_INFORMATION, "The data contradicts itself");

  private final Outcome outcome;
  private final String label;

  Reason(Outcome outcome, String label) {
    this.outcome = outcome;
    this.label = label;
  }

  /** The outcome that the reason is a reason for. */
  public Outcome outcome() {
    return outcome;
  }

  /** The words shown on the page. */
  public String label() {
    return label;
  }

  /** The code of the API, such as {@code identity-confirmed}. */
  public String code() {
    return name().toLowerCase(Locale.ROOT).replace('_', '-');
  }

  /** The reason with the code. */
  public static Optional<Reason> of(String code) {
    return Arrays.stream(values()).filter(reason -> reason.code().equals(code)).findFirst();
  }
}
