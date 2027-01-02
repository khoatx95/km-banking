package com.kbi.identity.domain;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A recovery of the credentials of one application (PRD-005). The version counts its transitions.
 */
public record Recovery(
    UUID id,
    Account account,
    State state,
    Set<WarningSign> signs,
    @Nullable Instant confirmedAt,
    @Nullable Objection objection,
    @Nullable UUID consentId,
    @Nullable ReviewDecision decision) {

  /** Whose credentials are replaced. */
  public record Account(UUID subjectId, UUID applicationId) {}

  /** Where the state machine is, since when, and after how many transitions. */
  public record State(RecoveryStatus status, long version, Instant since) {}

  /** Keeps an unchangeable copy. */
  public Recovery {
    signs = Set.copyOf(signs);
  }

  /** A new recovery in its first status. */
  public static Recovery started(UUID id, Account account, Set<WarningSign> signs, Instant now) {
    var state = new State(RecoveryStatus.STARTED, 1, now);
    return new Recovery(id, account, state, signs, null, null, null, null);
  }

  /** Where the state machine is. */
  public RecoveryStatus status() {
    return state.status();
  }

  /** After how many transitions. */
  public long version() {
    return state.version();
  }

  /** The application whose credentials are replaced. */
  public UUID applicationId() {
    return account.applicationId();
  }

  /** The customer. */
  public UUID subjectId() {
    return account.subjectId();
  }

  /** In the next status; a decision that led here is used up. */
  public Recovery moved(RecoveryStatus to, Instant now) {
    var next = new State(to, state.version() + 1, now);
    return new Recovery(id, account, next, signs, confirmedAt, objection, consentId, null);
  }

  /** Confirmed by an earlier credential. */
  public Recovery confirmed(Instant at) {
    return new Recovery(id, account, state, signs, at, objection, consentId, decision);
  }

  /** Objected to; a decision that did not see the objection no longer counts. */
  public Recovery objected(Objection raised) {
    return new Recovery(id, account, state, signs, confirmedAt, raised, consentId, null);
  }

  /** With the consent to the processing of the captures. */
  public Recovery consented(UUID consent) {
    return new Recovery(id, account, state, signs, confirmedAt, objection, consent, decision);
  }

  /** With the decision of the review. */
  public Recovery reviewed(ReviewDecision outcome) {
    return new Recovery(id, account, state, signs, confirmedAt, objection, consentId, outcome);
  }
}
