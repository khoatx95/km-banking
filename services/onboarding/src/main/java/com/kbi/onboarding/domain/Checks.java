package com.kbi.onboarding.domain;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * What the checks of an application gave, by reference only: no data about the person is kept here.
 */
public record Checks(
    @Nullable UUID ekycCheckId,
    @Nullable UUID screeningCheckId,
    @Nullable Instant screenedAt,
    @Nullable String phoneOwner,
    @Nullable UUID decisionId,
    boolean decisionMade,
    @Nullable String signedTermsDigest) {

  /** No check has run. */
  public static Checks none() {
    return new Checks(null, null, null, null, null, false, null);
  }

  Checks ekyc(UUID checkId) {
    return new Checks(
        checkId,
        screeningCheckId,
        screenedAt,
        phoneOwner,
        decisionId,
        decisionMade,
        signedTermsDigest);
  }

  Checks screening(UUID checkId, Instant at) {
    return new Checks(
        ekycCheckId, checkId, at, phoneOwner, decisionId, decisionMade, signedTermsDigest);
  }

  Checks phoneOwner(String outcome) {
    return new Checks(
        ekycCheckId,
        screeningCheckId,
        screenedAt,
        outcome,
        decisionId,
        decisionMade,
        signedTermsDigest);
  }

  Checks decision(@Nullable UUID id) {
    return new Checks(
        ekycCheckId,
        screeningCheckId,
        screenedAt,
        phoneOwner,
        id == null ? decisionId : id,
        true,
        signedTermsDigest);
  }

  Checks signed(String digest) {
    return new Checks(
        ekycCheckId, screeningCheckId, screenedAt, phoneOwner, decisionId, decisionMade, digest);
  }

  /** A new submission starts the checks again; the signature of the customer stays. */
  Checks again() {
    return new Checks(null, null, null, null, null, decisionMade, signedTermsDigest);
  }
}
