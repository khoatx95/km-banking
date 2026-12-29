package com.kbi.audit.domain;

import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A change of a legal hold: one person requests it and another confirms it (FR-026). */
public record LegalHoldRequest(
    UUID id, UUID applicationId, HoldTerms terms, Signoff requested, @Nullable Signoff confirmed) {

  /** This request confirmed by a second person. */
  public LegalHoldRequest confirmedBy(Signoff second) {
    if (second.person().equals(requested.person())) {
      throw new SamePersonException();
    }
    if (confirmed != null) {
      throw new HoldConflictException("the request is already confirmed");
    }
    return new LegalHoldRequest(id, applicationId, terms, requested, second);
  }
}
