package com.kbi.provisioning.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * The one request of an application (SAD-001 Data). Each delivery of its command gives one try
 * (SAD-001 One owner for retries): nothing here repeats a call by itself.
 *
 * @param applicationId the application
 * @param command the newest command for it
 * @param state how far it is
 * @param records what the core banking system holds, as far as known
 * @param progress the count of its tries and what keeps the next one waiting
 */
public record ProvisioningRequest(
    UUID applicationId,
    Command command,
    RequestState state,
    BankRecords records,
    Progress progress) {
  /** How many tries of one command may fail (PRD-001 FR-037). */
  public static final int MAX_TRIES = 5;

  /** How long one try may hold the request; longer than all its calls together. */
  public static final Duration HOLD = Duration.ofMinutes(3);

  /**
   * How long after a creation without a definite answer nothing is looked up or created: the
   * creation may still be running at the provider (SAD-002 Unknown outcomes).
   */
  public static final Duration COOLING = Duration.ofSeconds(60);

  /**
   * What has happened to a request.
   *
   * @param tries how many tries the newest command had
   * @param attempts how many tries the request had altogether
   * @param published how many events about it were published
   * @param heldUntil until when a running try holds it
   * @param coolingUntil until when an unanswered creation makes it wait
   */
  public record Progress(
      int tries,
      int attempts,
      long published,
      @Nullable Instant heldUntil,
      @Nullable Instant coolingUntil) {
    /** Nothing has happened yet. */
    public static final Progress NONE = new Progress(0, 0, 0, null, null);
  }

  /** The first request of an application. */
  public static ProvisioningRequest open(UUID applicationId, Command command) {
    return new ProvisioningRequest(
        applicationId, command, RequestState.OPEN, BankRecords.NONE, Progress.NONE);
  }

  /** The request after a command arrived: a new one, such as a retry, starts a new count. */
  public ProvisioningRequest received(Command next) {
    if (next.commandId().equals(command.commandId())) {
      return this;
    }
    RequestState again = state == RequestState.EXHAUSTED ? RequestState.OPEN : state;
    var fresh =
        new Progress(
            0,
            progress.attempts(),
            progress.published(),
            progress.heldUntil(),
            progress.coolingUntil());
    return new ProvisioningRequest(applicationId, next, again, records, fresh);
  }

  /** Whether a try or an unanswered creation makes a new try wait. */
  public boolean waiting(Instant now) {
    Instant held = progress.heldUntil();
    Instant cooling = progress.coolingUntil();
    return (held != null && now.isBefore(held)) || (cooling != null && now.isBefore(cooling));
  }

  /** The request held by a try that starts now. */
  public ProvisioningRequest held(Instant now) {
    var next =
        new Progress(
            progress.tries() + 1,
            progress.attempts() + 1,
            progress.published(),
            now.plus(HOLD),
            null);
    return new ProvisioningRequest(applicationId, command, state, records, next);
  }

  /**
   * The request after its try: free again, with what the try found, and waiting when a creation got
   * no definite answer.
   */
  public ProvisioningRequest released(BankRecords found, boolean unanswered, Instant now) {
    var next =
        new Progress(
            progress.tries(),
            progress.attempts(),
            progress.published(),
            null,
            unanswered ? now.plus(COOLING) : null);
    return new ProvisioningRequest(applicationId, command, state, found.or(records), next);
  }

  /** The request in another state. */
  public ProvisioningRequest in(RequestState next) {
    return new ProvisioningRequest(applicationId, command, next, records, progress);
  }

  /** The request with one more event published; its number orders the events. */
  public ProvisioningRequest announced() {
    var next =
        new Progress(
            progress.tries(),
            progress.attempts(),
            progress.published() + 1,
            progress.heldUntil(),
            progress.coolingUntil());
    return new ProvisioningRequest(applicationId, command, state, records, next);
  }

  /** Whether the tries of the newest command are used up. */
  public boolean spent() {
    return progress.tries() >= MAX_TRIES;
  }
}
