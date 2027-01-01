package com.kbi.console;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpRequest;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** What the console answers is what its contract says. */
class ContractIT extends Stack {
  private static final String ID = "6f0e3a52-6c77-4b57-9d8b-51a5d0b1f001";
  private static final String QUEUE = "{\"items\":[],\"nextCursor\":null}";

  @Test
  @Tag("CONTRACT-001")
  @Tag("CONTRACT-002")
  @Tag("CONTRACT-004")
  @Tag("CONTRACT-007")
  @Tag("API-001")
  @Tag("API-007")
  void pagesAndRedirectsAreAsDocumented() {
    REVIEW.responder = request -> Upstream.Reply.json(200, QUEUE);
    Browser reviewer = signedIn("reviewer");

    assertThat(Contracts.problems("get", "/console", reviewer.get("/console"))).isEmpty();
    assertThat(Contracts.problems("get", "/console/cases", reviewer.get("/console/cases")))
        .isEmpty();
    assertThat(Contracts.problems("get", "/console", send(request("/console").GET()))).isEmpty();
    assertThat(
            Contracts.problems("get", "/console/sign-in", send(request("/console/sign-in").GET())))
        .isEmpty();
    assertThat(
            Contracts.problems(
                "post", "/console/sign-out", reviewer.submit("/console", "/console/sign-out", "")))
        .isEmpty();
  }

  @Test
  @Tag("CONTRACT-003")
  @Tag("API-003")
  @Tag("ERR-001")
  void refusalsAreAsDocumented() {
    Browser reviewer = signedIn("reviewer");
    String path = "/console/cases/{caseId}";
    for (int status : new int[] {404, 503}) {
      REVIEW.responder = request -> Upstream.Reply.json(status, "{}");

      var page = reviewer.get("/console/cases/" + ID);

      assertThat(page.statusCode()).isEqualTo(status);
      assertThat(Contracts.problems("get", path, page)).isEmpty();
    }
  }

  @Test
  @Tag("ERR-002")
  @Tag("API-002")
  void callerThatAsksForNoHtmlGetsProblemDocument() {
    Browser reviewer = signedIn("reviewer");

    var answer =
        send(request("/console/cases/not-a-case").header("Cookie", reviewer.cookie()).GET());

    assertThat(answer.statusCode()).isEqualTo(400);
    assertThat(answer.headers().firstValue("Content-Type").orElse(""))
        .startsWith("application/problem+json");
    assertThat(answer.body())
        .contains("\"status\":400", "The values were not accepted.")
        .doesNotContain("Exception", "at com.");
    assertThat(Contracts.problems("get", "/console/cases/{caseId}", answer)).isEmpty();
  }

  @Test
  @Tag("API-004")
  void stepThatIsAlreadyDoneIsConflict() {
    REVIEW.responder =
        request ->
            request.method().equals("GET")
                ? Upstream.Reply.json(200, QUEUE)
                : Upstream.Reply.json(409, "{}");
    Browser reviewer = signedIn("reviewer");
    String form = "_csrf=" + formToken(reviewer.get("/console").body());

    var answer = reviewer.post("/console/cases/" + ID + "/take", form);

    assertThat(answer.statusCode()).isEqualTo(409);
    assertThat(Contracts.problems("post", "/console/cases/{caseId}/take", answer)).isEmpty();
  }

  @Test
  @Tag("API-005")
  void methodThatPageDoesNotHaveIsRefused() {
    Browser reviewer = signedIn("reviewer");
    String token = formToken(reviewer.get("/console").body());

    var answer =
        send(
            request("/console/cases/" + ID + "/take")
                .header("Cookie", reviewer.cookie())
                .header("X-CSRF-TOKEN", token)
                .DELETE());

    assertThat(answer.statusCode()).isEqualTo(405);
    assertThat(REVIEW.received).isEmpty();
  }

  @Test
  @Tag("API-010")
  @Tag("INPUT-12")
  void bodyThatIsNotTheFormIsRefused() {
    Browser reviewer = signedIn("reviewer");
    String token = formToken(reviewer.get("/console").body());

    var answer =
        send(
            request("/console/cases/" + ID + "/proposal")
                .header("Cookie", reviewer.cookie())
                .header("X-CSRF-TOKEN", token)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"reason\":")));

    assertThat(answer.statusCode()).isEqualTo(400);
    assertThat(REVIEW.received).isEmpty();
  }

  @Test
  @Tag("API-008")
  void theNextPageOfListIsAskedForWithItsCursor() {
    REVIEW.responder =
        request -> Upstream.Reply.json(200, "{\"items\":[],\"nextCursor\":\"" + ID + "\"}");
    Browser reviewer = signedIn("reviewer");

    assertThat(reviewer.get("/console/cases").body()).contains("cursor=" + ID);
    reviewer.get("/console/cases?cursor=" + ID);

    assertThat(REVIEW.received.get(REVIEW.received.size() - 1).query()).isEqualTo("cursor=" + ID);
  }

  @Test
  @Tag("INPUT-03")
  @Tag("INPUT-09")
  @Tag("INPUT-11")
  @Tag("INPUT-06")
  void anIdentifierThatIsNotOneReachesNoService() {
    Browser reviewer = signedIn("reviewer", "operator");

    for (String path :
        new String[] {
          "/console/cases/..%2f..%2fadmin",
          "/console/cases/x%27%20or%201=1",
          "/console/cases?cursor=http://attacker.example"
        }) {
      assertThat(reviewer.get(path).statusCode()).as(path).isIn(400, 500);
    }
    var forged = send(request("/console").header("Cookie", "__Host-console=x' or '1'='1").GET());

    assertThat(forged.statusCode()).isEqualTo(303);
    assertThat(REVIEW.received).isEmpty();
  }

  @Test
  @Tag("INPUT-05")
  void theOutcomeFollowsFromTheReasonAndNothingElseIsTaken() {
    Browser reviewer = signedIn("reviewer");
    String form = "_csrf=" + formToken(reviewer.get("/console").body());

    reviewer.post(
        "/console/cases/" + ID + "/proposal",
        form + "&reason=suspected-fraud&outcome=APPROVE&byMe=false");

    assertThat(REVIEW.to("/v1/cases/" + ID + "/proposal"))
        .singleElement()
        .satisfies(request ->
            assertThat(request.body())
                .contains("\"outcome\":\"REJECT\"")
                .doesNotContain("APPROVE", "byMe"));
  }

  @Test
  @Tag("INPUT-01")
  void formWithoutFieldIsRefused() {
    Browser reviewer = signedIn("reviewer");
    String form = "_csrf=" + formToken(reviewer.get("/console").body());

    var answer = reviewer.post("/console/cases/" + ID + "/confirmation", form);

    assertThat(answer.statusCode()).isEqualTo(400);
    assertThat(REVIEW.received).isEmpty();
  }

  @Test
  @Tag("ERR-004")
  void formThatCannotBeReadIsProblemDocumentToo() {
    var answer =
        send(
            request("/console/cases/0/files/0")
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString("=null")));

    assertThat(answer.statusCode()).isEqualTo(400);
    assertThat(answer.headers().firstValue("Content-Type").orElse(""))
        .startsWith("application/problem+json");
    assertThat(answer.body()).contains("Something went wrong").doesNotContain("Exception", "path");
  }

  @Test
  void theNewPagesAndUploadsAreAsDocumented() {
    AUDIT.responder = request -> Upstream.Reply.json(200, "{\"items\":[]}");
    SCREENING.responder = request -> Upstream.Reply.json(200, "{\"items\":[]}");
    Browser auditor = signedIn("auditor");
    Browser compliance = signedIn("compliance");

    assertThat(
            Contracts.problems(
                "get", "/console/audit", auditor.get("/console/audit?actor=someone")))
        .isEmpty();
    assertThat(Contracts.problems("get", "/console/holds", auditor.get("/console/holds")))
        .isEmpty();
    assertThat(
            Contracts.problems("get", "/console/blocklist", compliance.get("/console/blocklist")))
        .isEmpty();
    var broken =
        send(
            request("/console/blocklist")
                .header("Cookie", compliance.cookie())
                .header("Content-Type", "multipart/form-data; boundary=x")
                .POST(HttpRequest.BodyPublishers.ofString("not a part")));
    assertThat(Contracts.problems("post", "/console/blocklist", broken)).isEmpty();
    assertThat(SCREENING.received).filteredOn(r -> !r.method().equals("GET")).isEmpty();
  }
}
