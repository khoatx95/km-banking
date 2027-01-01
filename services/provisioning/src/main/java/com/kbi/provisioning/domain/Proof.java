package com.kbi.provisioning.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * What the owners of the decision and of the signature published about one application, so that the
 * account does not depend on the word of the orchestrator alone (PRD-001 FR-035).
 *
 * @param decision the newest decision of the risk rules
 * @param review the newest answer of the reviewers
 * @param signature the signed terms
 */
public record Proof(@Nullable Decision decision, @Nullable Review review, Signature signature) {
  /** How old the last screening may be when provisioning starts (PRD-001 FR-028). */
  public static final Duration SCREENING_FRESH = Duration.ofHours(24);

  /** Nothing published yet. */
  public static final Proof NONE = new Proof(null, null, new Signature(null, null, null));

  /**
   * A decision of the rules.
   *
   * @param decisionId its identifier
   * @param outcome APPROVE, REVIEW or REJECT
   * @param at when it was published
   */
  public record Decision(UUID decisionId, String outcome, Instant at) {}

  /**
   * An answer of the reviewers.
   *
   * @param outcome APPROVE, REJECT or MORE_INFORMATION
   * @param at when it was published
   */
  public record Review(String outcome, Instant at) {}

  /**
   * The signed terms.
   *
   * @param digest their digest
   * @param signedAt when they were signed
   * @param voidedAt when a signature was last voided
   */
  public record Signature(
      @Nullable String digest, @Nullable Instant signedAt, @Nullable Instant voidedAt) {}

  /** The first of the three conditions of the command that does not hold, as a code. */
  public Optional<String> missing(Command command, Instant now) {
    if (!approved(command.decisionId())) {
      return Optional.of("not-approved");
    }
    if (!signed(command.termsDigest())) {
      return Optional.of("terms-not-signed");
    }
    Instant screened = command.screenedAt();
    if (screened == null || screened.plus(SCREENING_FRESH).isBefore(now)) {
      return Optional.of("screening-outdated");
    }
    return Optional.empty();
  }

  /** An approval of the rules, or their referral and a later approval of two reviewers. */
  private boolean approved(@Nullable UUID decisionId) {
    Decision newest = decision;
    if (newest == null || !newest.decisionId().equals(decisionId)) {
      return false;
    }
    Review answer = review;
    boolean referred =
        newest.outcome().equals("REVIEW")
            && answer != null
            && answer.outcome().equals("APPROVE")
            && !answer.at().isBefore(newest.at());
    return newest.outcome().equals("APPROVE") || referred;
  }

  private boolean signed(@Nullable String digest) {
    Instant at = signature.signedAt();
    Instant voided = signature.voidedAt();
    return digest != null
        && at != null
        && Objects.equals(signature.digest(), digest)
        && (voided == null || voided.isBefore(at));
  }
}
