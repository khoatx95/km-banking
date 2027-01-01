package com.kbi.onboarding.domain;

import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One application and where it is.
 *
 * @param identity which application it is and whose; this never changes
 * @param status the status of PRD-001
 * @param reason the neutral reason code of the last change, if it has one
 * @param sequence the number of status changes so far
 * @param steps what the customer has done
 * @param checks what the checks gave
 * @param accepted the terms that the customer accepted since the present status was entered
 */
public record Workflow(
    Identity identity,
    ApplicationStatus status,
    @Nullable String reason,
    long sequence,
    Steps steps,
    Checks checks,
    @Nullable Terms accepted) {

  /**
   * Which application it is.
   *
   * @param applicationId the application
   * @param subjectId the verified phone number's holder at the identity service; no phone number
   * @param deviceThumbprint the SHA-256 of the public key of the bound device
   * @param version the workflow version it started with
   */
  public record Identity(
      UUID applicationId, UUID subjectId, String deviceThumbprint, int version) {}

  /** A new application in {@code DRAFT}. */
  public static Workflow start(Identity identity) {
    return new Workflow(
        identity, ApplicationStatus.DRAFT, null, 0, Steps.none(), Checks.none(), null);
  }

  /** The application. */
  public UUID id() {
    return identity.applicationId();
  }

  /** With what the customer has now done. */
  public Workflow with(Steps done) {
    return new Workflow(identity, status, reason, sequence, done, checks, accepted);
  }

  Workflow with(Checks known) {
    return new Workflow(identity, status, reason, sequence, steps, known, accepted);
  }

  Workflow moved(ApplicationStatus to, @Nullable String why) {
    // An acceptance belongs to the stay in the status in which it was given.
    return new Workflow(identity, to, why, sequence + 1, steps, checks, null);
  }

  Workflow accepting(Terms terms) {
    return new Workflow(identity, status, reason, sequence, steps, checks, terms);
  }

  /** Whether the customer has to accept the terms before they are signed. */
  public boolean needsAcceptance() {
    return identity.version() >= TransitionTable.TERMS_ACCEPTANCE;
  }

  /** The terms of a signature asked for now: the accepted ones, or those in force. */
  public Terms termsToSign(Terms current) {
    return accepted == null ? current : accepted;
  }
}
