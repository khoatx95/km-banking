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
 */
public record Workflow(
    Identity identity,
    ApplicationStatus status,
    @Nullable String reason,
    long sequence,
    Steps steps,
    Checks checks) {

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
  public static Workflow start(UUID applicationId, UUID subjectId, String deviceThumbprint) {
    return new Workflow(
        new Identity(applicationId, subjectId, deviceThumbprint, TransitionTable.CURRENT),
        ApplicationStatus.DRAFT,
        null,
        0,
        Steps.none(),
        Checks.none());
  }

  /** The application. */
  public UUID id() {
    return identity.applicationId();
  }

  /** With what the customer has now done. */
  public Workflow with(Steps done) {
    return new Workflow(identity, status, reason, sequence, done, checks);
  }

  Workflow with(Checks known) {
    return new Workflow(identity, status, reason, sequence, steps, known);
  }

  Workflow moved(ApplicationStatus to, @Nullable String why) {
    return new Workflow(identity, to, why, sequence + 1, steps, checks);
  }
}
