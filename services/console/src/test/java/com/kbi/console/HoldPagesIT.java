package com.kbi.console;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Legal holds (PRD-004 FR-021, FR-022). */
class HoldPagesIT extends Stack {
  static final String APPLICATION = "4f0e3a52-6c77-4b57-9d8b-51a5d0b1f001";
  static final String OF_ANOTHER = "7a0e3a52-6c77-4b57-9d8b-51a5d0b1f002";
  static final String OWN = "8b0e3a52-6c77-4b57-9d8b-51a5d0b1f003";

  private static String request(String id, String by) {
    return "{\"requestId\":\""
        + id
        + "\",\"applicationId\":\""
        + APPLICATION
        + "\",\"change\":\"PLACE\",\"reasonCode\":\"COURT_ORDER\",\"caseReference\":\"CASE-7\","
        + "\"status\":\"PENDING_CONFIRMATION\",\"requestedBy\":\""
        + by
        + "\",\"requestedAt\":\"2026-01-05T02:00:00Z\",\"awaitedServices\":[]}";
  }

  @BeforeEach
  void twoRequests() {
    AUDIT.responder =
        request ->
            Upstream.Reply.json(
                200,
                request.method().equals("GET")
                    ? "{\"items\":["
                        + request(OF_ANOTHER, "subject-of-someone")
                        + ","
                        + request(OWN, "subject-of-compliance")
                        + "]}"
                    : "{}");
  }

  private static String confirmation(String id) {
    return "/console/holds/" + id + "/confirmation";
  }

  @Test
  void theCompliancePersonConfirmsTheRequestOfAnotherButNotTheirOwn() {
    Browser compliance = signedIn("compliance");

    var page = compliance.get("/console/holds");
    var answer = compliance.submit("/console/holds", confirmation(OF_ANOTHER), "");

    assertThat(page.body())
        .contains(APPLICATION, "COURT_ORDER", "CASE-7", "waits for a second person")
        .contains(confirmation(OF_ANOTHER))
        .doesNotContain(confirmation(OWN));
    assertThat(AUDIT.received.get(0).query()).isEqualTo("status=PENDING_CONFIRMATION");
    assertThat(answer.statusCode()).isEqualTo(303);
    assertThat(AUDIT.to("/v1/legal-holds/" + OF_ANOTHER + "/confirmations")).hasSize(1);
  }

  @Test
  void theOwnRequestThatAuditRefusesAsksForSecondPerson() {
    Browser compliance = signedIn("compliance");
    String form = "_csrf=" + formToken(compliance.get("/console/holds").body());
    AUDIT.responder = request -> Upstream.Reply.json(403, "{\"detail\":\"words-of-audit\"}");

    var answer = compliance.post(confirmation(OWN), form);

    assertThat(answer.statusCode()).isEqualTo(403);
    assertThat(answer.body())
        .contains("A second person has to do this.")
        .doesNotContain("words-of-audit");
  }

  @Test
  void theCompliancePersonAsksForHold() {
    Browser compliance = signedIn("compliance");

    var answer =
        compliance.submit(
            "/console/holds",
            "/console/holds",
            "applicationId="
                + APPLICATION
                + "&change=LIFT&reasonCode=MATTER_CLOSED&caseReference=CASE-7");

    assertThat(answer.statusCode()).isEqualTo(303);
    assertThat(AUDIT.to("/v1/legal-holds").stream().filter(r -> r.method().equals("POST")))
        .singleElement()
        .satisfies(sent ->
            assertThat(sent.body())
                .contains(
                    "\"applicationId\":\"" + APPLICATION + "\"",
                    "\"change\":\"LIFT\"",
                    "\"reasonCode\":\"MATTER_CLOSED\"",
                    "\"caseReference\":\"CASE-7\""));
  }

  @Test
  void anAuditorSeesTheRequestsAndCanDoNothingWithThem() {
    Browser auditor = signedIn("auditor");

    var page = auditor.get("/console/holds?status=IN_EFFECT");
    String form = "_csrf=" + formToken(page.body());

    assertThat(page.body()).contains("CASE-7").doesNotContain("/confirmation", "Ask for a change");
    assertThat(auditor.post(confirmation(OF_ANOTHER), form).statusCode()).isEqualTo(403);
    assertThat(auditor.post("/console/holds", form).statusCode()).isEqualTo(403);
    assertThat(AUDIT.received).extracting(Upstream.Received::method).isEqualTo(List.of("GET"));
  }

  @Test
  void personWithBothRolesSeesNeitherSet() {
    Browser both = signedIn("auditor", "compliance");

    assertThat(both.get("/console/holds").statusCode()).isEqualTo(403);
    assertThat(both.get("/console").body()).contains("Your roles open no page");
    assertThat(AUDIT.received).isEmpty();
  }

  @Test
  void valuesOfTheRequestThatAreNotOfTheListsReachNoService() {
    Browser compliance = signedIn("compliance");
    String form = "_csrf=" + formToken(compliance.get("/console/holds").body());
    AUDIT.received.clear();

    var answer =
        compliance.post(
            "/console/holds",
            form
                + "&applicationId="
                + APPLICATION
                + "&change=DELETE&reasonCode=NONE&caseReference=x");

    assertThat(answer.statusCode()).isEqualTo(400);
    assertThat(AUDIT.received).isEmpty();
  }
}
