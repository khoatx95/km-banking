package com.kbi.console;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The page of support (PRD-005 FR-002, FR-017): by phone number, and no customer data. */
class SupportPagesIT extends Stack {
  private static final String PAGE = "/console/support";
  private static final String SUSPENSIONS = PAGE + "/suspensions";
  private static final String OBJECTIONS = PAGE + "/objections";
  private static final String NUMBER = "phoneNumber=%2B84+900+000+001";

  @BeforeEach
  void identityAnswers() {
    IDENTITY.responder = request -> Upstream.Reply.json(200, "{\"outcome\":\"DONE\"}");
  }

  @Test
  void supportSuspendsByNumberAndSeesOnlyTheOutcome() {
    Browser support = signedIn("support");

    var answer = support.submit(PAGE, SUSPENSIONS, NUMBER + "&reasonCode=STOLEN_DEVICE");

    assertThat(answer.statusCode()).isEqualTo(200);
    assertThat(answer.body()).contains("Result: <strong>DONE</strong>").doesNotContain("900");
    assertThat(IDENTITY.received)
        .singleElement()
        .satisfies(sent -> {
          assertThat(sent.path()).isEqualTo("/v1/support-suspensions");
          assertThat(sent.body())
              .contains("\"phoneNumber\":\"+84900000001\"", "\"reasonCode\":\"STOLEN_DEVICE\"");
        });
  }

  @Test
  void supportRecordsObjectionForCaller() {
    IDENTITY.responder = request -> Upstream.Reply.json(200, "{\"outcome\":\"NO_ACCOUNT\"}");

    var answer = signedIn("support").submit(PAGE, OBJECTIONS, NUMBER);

    assertThat(answer.body()).contains("Result: <strong>NO_ACCOUNT</strong>");
    assertThat(IDENTITY.received)
        .singleElement()
        .satisfies(sent -> assertThat(sent.path()).isEqualTo("/v1/support-objections"));
  }

  @Test
  @Tag("INPUT-01")
  void numberOrReasonThatCannotBeReadReachesNobody() {
    Browser support = signedIn("support");

    for (String form :
        new String[] {
          "phoneNumber=0900000001&reasonCode=SIM_LOST", NUMBER + "&reasonCode=BECAUSE", NUMBER
        }) {
      assertThat(support.submit(PAGE, SUSPENSIONS, form).statusCode()).as(form).isEqualTo(400);
    }
    assertThat(IDENTITY.received).isEmpty();
  }

  @Test
  @Tag("AUTHZ-001")
  @Tag("AUTHZ-02")
  void supportSeesNoOtherPageAndNoOtherRoleSeesSupport() {
    Browser support = signedIn("support");
    Browser others = signedIn("reviewer", "operator", "auditor", "compliance");
    final String token = formToken(others.get("/console").body());

    assertThat(support.get("/console").body())
        .contains(PAGE)
        .doesNotContain("/console/cases", "/console/applications", "/console/audit");
    for (String path : new String[] {"/console/cases", "/console/applications", "/console/audit"}) {
      assertThat(support.get(path).statusCode()).as(path).isEqualTo(403);
    }
    assertThat(others.get(PAGE).statusCode()).isEqualTo(403);
    assertThat(others.post(SUSPENSIONS, "_csrf=" + token + "&" + NUMBER).statusCode())
        .isEqualTo(403);
    assertThat(IDENTITY.received).isEmpty();
  }
}
