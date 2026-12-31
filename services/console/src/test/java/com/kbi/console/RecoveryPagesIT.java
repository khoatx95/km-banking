package com.kbi.console;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Stopped applications (PRD-004 FR-018). */
class RecoveryPagesIT extends Stack {
  static final String APPLICATION = "4f0e3a52-6c77-4b57-9d8b-51a5d0b1f001";

  @BeforeEach
  void oneApplication() {
    ONBOARDING.responder =
        request ->
            Upstream.Reply.json(
                200,
                "{\"items\":[{\"applicationId\":\""
                    + APPLICATION
                    + "\",\"since\":\"2026-01-05T02:00:00Z\","
                    + "\"reasonCode\":\"PROVISIONING_FAILED\"}],"
                    + "\"nextCursor\":\"abc123\"}");
  }

  @Test
  void anOperatorSeesTheStoppedApplications() {
    var page = signedIn("operator").get("/console/applications");

    assertThat(page.body())
        .contains(APPLICATION, "2026-01-05 02:00 UTC", "PROVISIONING_FAILED", "cursor=abc123");
    assertThat(ONBOARDING.received.get(0).query()).isEqualTo("status=MANUAL_RECOVERY");
    assertThat(ONBOARDING.received.get(0).headers().get("authorization"))
        .isEqualTo("Bearer token-for-onboarding");
  }

  @Test
  void anOperatorRetries() {
    Browser operator = signedIn("operator");

    var answer =
        operator.submit(
            "/console/applications", "/console/applications/" + APPLICATION + "/retry", "");

    assertThat(answer.statusCode()).isEqualTo(303);
    assertThat(ONBOARDING.to("/v1/applications/" + APPLICATION + "/retries")).hasSize(1);
  }

  @Test
  void givingUpNeedsConfirmationPageFirst() {
    Browser operator = signedIn("operator");
    String page = "/console/applications/" + APPLICATION + "/abandon";

    assertThat(operator.get(page).body()).contains("cannot be reversed");
    assertThat(ONBOARDING.to("/v1/applications/" + APPLICATION + "/abandonments")).isEmpty();

    var answer = operator.submit(page, page, "");

    assertThat(answer.statusCode()).isEqualTo(303);
    assertThat(ONBOARDING.to("/v1/applications/" + APPLICATION + "/abandonments")).hasSize(1);
  }
}
