package com.kbi.identity.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * From the check results, the warning signs, the objection and the confirmation to one event
 * (SAD-005 From the results to a status, Decisions of a review).
 */
public final class RecoveryRules {

  private RecoveryRules() {}

  /**
   * The event that the stored facts allow, if they allow one. The wait itself ends by its timer and
   * is not decided here.
   *
   * @param confirmed whether the confirmation of an earlier credential still counts
   */
  public static Optional<RecoveryEvent> decide(
      Recovery recovery, CheckResults results, boolean confirmed) {
    return switch (recovery.status()) {
      case CHECKING ->
          results.complete()
              ? Optional.of(afterChecks(recovery, results, confirmed))
              : Optional.empty();
      case IN_REVIEW ->
          Optional.ofNullable(recovery.decision())
              .map(decision -> afterReview(recovery, decision, confirmed));
      default -> Optional.empty();
    };
  }

  /** The reasons that the reviewer sees; none means that no review is needed. */
  public static List<String> reviewReasons(Recovery recovery, CheckResults results) {
    List<String> reasons = new ArrayList<>();
    for (WarningSign sign : WarningSign.values()) {
      if (recovery.signs().contains(sign)) {
        reasons.add(sign.code());
      }
    }
    if (results.ekyc() == EkycOutcome.INCONCLUSIVE) {
      reasons.add("check-inconclusive");
    }
    if (results.owner() == OwnerOutcome.MISMATCH) {
      reasons.add("sim-owner-mismatch");
    } else if (results.owner() == OwnerOutcome.UNAVAILABLE) {
      reasons.add("sim-owner-unavailable");
    }
    if (recovery.objection() != null) {
      reasons.add("objection");
    }
    return List.copyOf(reasons);
  }

  private static RecoveryEvent afterChecks(
      Recovery recovery, CheckResults results, boolean confirmed) {
    if (results.ekyc() == EkycOutcome.FAILED) {
      return RecoveryEvent.CHECKS_FAILED;
    }
    if (results.ekyc() == EkycOutcome.RECAPTURE) {
      return RecoveryEvent.RECAPTURE_REQUESTED;
    }
    if (!reviewReasons(recovery, results).isEmpty()) {
      return RecoveryEvent.REVIEW_REQUIRED;
    }
    return confirmed
        ? RecoveryEvent.CHECKS_PASSED_WITH_EARLIER_CREDENTIAL
        : RecoveryEvent.CHECKS_PASSED;
  }

  private static RecoveryEvent afterReview(
      Recovery recovery, ReviewDecision decision, boolean confirmed) {
    if (decision == ReviewDecision.REJECT) {
      return RecoveryEvent.REVIEW_REJECTED;
    }
    if (decision == ReviewDecision.MORE_INFORMATION) {
      return RecoveryEvent.INFORMATION_REQUESTED;
    }
    if (recovery.objection() != null) {
      return RecoveryEvent.OBJECTION_DISMISSED;
    }
    return confirmed
        ? RecoveryEvent.REVIEW_APPROVED_WITH_EARLIER_CREDENTIAL
        : RecoveryEvent.REVIEW_APPROVED;
  }
}
