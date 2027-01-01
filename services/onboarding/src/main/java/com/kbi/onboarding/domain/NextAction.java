package com.kbi.onboarding.domain;

/** What the customer has to do next (PRD-001 FR-008). */
public enum NextAction {
  GIVE_CONSENT,
  REGISTER_PASSKEY,
  CAPTURE_AND_SUBMIT,
  SIGN_TERMS,
  WAIT,
  NONE;

  /** The next action of the application. */
  public static NextAction of(Workflow workflow) {
    return switch (workflow.status()) {
      case DRAFT -> draft(workflow.steps());
      case SIGNING_PENDING -> signing(workflow);
      default -> workflow.status().terminal() ? NONE : WAIT;
    };
  }

  private static NextAction signing(Workflow workflow) {
    // Without an acceptance step the customer has nothing to do while the signature is made.
    return workflow.needsAcceptance() && workflow.accepted() == null ? SIGN_TERMS : WAIT;
  }

  private static NextAction draft(Steps steps) {
    if (!steps.consents().containsAll(Steps.REQUIRED_CONSENTS)) {
      return GIVE_CONSENT;
    }
    return steps.passkeyRegistered() ? CAPTURE_AND_SUBMIT : REGISTER_PASSKEY;
  }
}
