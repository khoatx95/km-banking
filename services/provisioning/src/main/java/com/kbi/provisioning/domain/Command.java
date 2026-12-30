package com.kbi.provisioning.domain;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * The command of onboarding to open the account. It carries references only; what they refer to is
 * checked against the events of the owners (PRD-001 FR-035).
 *
 * @param commandId the command its result answers
 * @param decisionId the risk decision, if the command names one
 * @param termsDigest the digest of the signed terms, if the command names one
 * @param screenedAt when the last screening ran, if the command says so
 */
public record Command(
    UUID commandId,
    @Nullable UUID decisionId,
    @Nullable String termsDigest,
    @Nullable Instant screenedAt) {
  /** A command that only names itself, as the one that closes the records does. */
  public static Command of(UUID commandId) {
    return new Command(commandId, null, null, null);
  }
}
