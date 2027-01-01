package com.kbi.onboarding.adapter.in.messaging;

import com.kbi.onboarding.domain.Step;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/** How each result topic is read: its schema, its step and where its values are. */
final class ResultRoutes {
  /**
   * One result topic.
   *
   * @param topic the topic
   * @param schema the schema of its events
   * @param step the step it answers
   * @param outcome the outcome, when the topic says it by itself
   * @param reference the field that names the check or decision, if any
   */
  record Route(
      String topic,
      String schema,
      Step step,
      @Nullable String outcome,
      @Nullable String reference) {}

  static final List<Route> ALL =
      List.of(
          decided(Step.EKYC, "EkycCheckCompleted", "checkId"),
          decided(Step.PHONE_OWNER, "PhoneOwnerChecked", null),
          decided(Step.SCREENING, "ScreeningCheckCompleted", "checkId"),
          decided(Step.DECISION, "RiskDecisionMade", "decisionId"),
          decided(Step.REVIEW, "ReviewCaseDecided", null),
          said(Step.SIGNING, "TermsSigned", "SIGNED"),
          said(Step.PROVISIONING, "AccountCreated", "ACCOUNT_CREATED"),
          new Route(
              "provisioning.attempts-exhausted.v1",
              "AttemptsExhausted",
              Step.PROVISIONING,
              "ATTEMPTS_EXHAUSTED",
              null),
          said(Step.CREDENTIAL_DISABLE, "CredentialDisabled", "DONE"),
          said(Step.TERMS_VOID, "TermsVoided", "DONE"));

  private ResultRoutes() {}

  static Optional<Route> of(String topic) {
    return ALL.stream().filter(route -> route.topic().equals(topic)).findFirst();
  }

  private static Route decided(Step step, String schema, @Nullable String reference) {
    return new Route(step.resultTopic(), schema, step, null, reference);
  }

  private static Route said(Step step, String schema, String outcome) {
    return new Route(step.resultTopic(), schema, step, outcome, null);
  }
}
