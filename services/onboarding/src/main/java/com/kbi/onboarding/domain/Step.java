package com.kbi.onboarding.domain;

import java.util.Locale;
import java.util.Optional;

/** One command that another service carries out (PRD-001 Commands and results). */
public enum Step {
  EKYC("ekyc-requested", "ekyc.check-completed.v1", true),
  PHONE_OWNER("phone-owner-requested", "identity.phone-owner-checked.v1", true),
  SCREENING("screening-requested", "screening.check-completed.v1", true),
  DECISION("decision-requested", "risk.decision-made.v1", true),
  // A case waits for people, so the command is not sent again (DEC-025).
  REVIEW("review-requested", "review.case-decided.v1", false),
  SIGNING("signing-requested", "document.terms-signed.v1", true),
  PROVISIONING("provisioning-requested", "provisioning.account-created.v1", true),
  CREDENTIAL_DISABLE("credential-disable-requested", "identity.credential-disabled.v1", true),
  CLOSURE("closure-requested", "provisioning.account-closed.v1", true),
  TERMS_VOID("terms-void-requested", "document.terms-voided.v1", true);

  private final String command;
  private final String resultTopic;
  private final boolean sentAgain;

  Step(String command, String resultTopic, boolean sentAgain) {
    this.command = command;
    this.resultTopic = resultTopic;
    this.sentAgain = sentAgain;
  }

  /** The name of the command event. */
  public String command() {
    return command;
  }

  /** The topic the result arrives on. */
  public String resultTopic() {
    return resultTopic;
  }

  /** Whether an unanswered command is sent again (PRD-001 FR-006). */
  public boolean sentAgain() {
    return sentAgain;
  }

  /** The name in metrics and audit entries. */
  public String code() {
    return name().toLowerCase(Locale.ROOT).replace('_', '-');
  }

  /** The step that the next compensation command belongs to, in reverse order (FR-010). */
  public Optional<Step> nextCompensation() {
    return switch (this) {
      case CREDENTIAL_DISABLE -> Optional.of(CLOSURE);
      case CLOSURE -> Optional.of(TERMS_VOID);
      default -> Optional.empty();
    };
  }
}
