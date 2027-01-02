package com.kbi.console;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The queue, a case and its steps (PRD-004 FR-015 to FR-017, AC-014, AC-015). */
class ReviewPagesIT extends Stack {
  static final String CASE = "3f0e3a52-6c77-4b57-9d8b-51a5d0b1f001";
  static final String FILE = "3f0e3a52-6c77-4b57-9d8b-51a5d0b1f002";

  private static String reviewCase(boolean mine, String status, String proposal) {
    return "{\"caseId\":\""
        + CASE
        + "\",\"applicationId\":\"3f0e3a52-6c77-4b57-9d8b-51a5d0b1f003\",\"priority\":\"HIGH\","
        + "\"status\":\""
        + status
        + "\",\"openedAt\":\"2026-01-05T02:00:00Z\",\"dueAt\":\"2026-01-05T06:00:00Z\","
        + "\"riskReasons\":[\"SCREENING_MATCH\"],\"assigned\":"
        + mine
        + ",\"mine\":"
        + mine
        + ",\"proposal\":"
        + proposal
        + "}";
  }

  private static String recoveryCase() {
    String objected =
        "{\"source\":\"SUPPORT\",\"at\":\"2026-01-05T03:00:00Z\",\"duringWait\":true,"
            + "\"staff\":\"subject-of-support\"}";
    return reviewCase(true, "OPEN", "null")
        .replace("\"priority\"", "\"type\":\"RECOVERY\",\"priority\"")
        .replace("\"proposal\":null}", "\"proposal\":null,\"objection\":" + objected + "}");
  }

  @Test
  void recoveryCaseShowsTheObjectionAndBothFaceScoresAndNoIdentity() {
    String details =
        "{\"reviewCase\":"
            + recoveryCase()
            + ",\"identityNumber\":\"\",\"risk\":null,\"screening\":null,\"ekyc\":"
            + "{\"outcome\":\"REFERRED\",\"reasonCodes\":[],\"faceMatchScore\":0.91,"
            + "\"onboardingFaceMatchScore\":0.42,\"attackScore\":0.01,\"textConfidence\":null},"
            + "\"files\":[]}";
    REVIEW.responder =
        request ->
            Upstream.Reply.json(
                200,
                request.path().equals("/v1/cases")
                    ? "{\"items\":[" + recoveryCase() + "],\"nextCursor\":null}"
                    : details);
    Browser reviewer = signedIn("reviewer");

    var queue = reviewer.get("/console/cases");
    var page = reviewer.get("/console/cases/" + CASE);

    assertThat(queue.body()).contains("Recovery, objected");
    assertThat(page.body())
        .contains("Recovery case", "recorded by support", "had started", "subject-of-support")
        .contains("Face against the onboarding selfie", "0.42")
        .doesNotContain("Identity number", "/identity\"");
  }

  private static String details(boolean mine, String status, String proposal) {
    return "{\"reviewCase\":"
        + reviewCase(mine, status, proposal)
        + ",\"identityNumber\":\"********1234\",\"risk\":{\"outcome\":\"REVIEW\",\"score\":70,"
        + "\"reasonCodes\":[\"SCREENING_MATCH\"],\"policyVersion\":\"v1\",\"ekycCheckId\":null,"
        + "\"screeningCheckId\":null,\"simOwner\":\"MATCH\"},\"ekyc\":{\"outcome\":\"PASSED\","
        + "\"reasonCodes\":[],\"faceMatchScore\":0.93,\"attackScore\":null,"
        + "\"textConfidence\":0.99},\"screening\":{\"outcome\":\"MATCH\",\"reasonCodes\":[],"
        + "\"matches\":[{\"source\":\"internal\",\"list\":\"blocklist\",\"listVersion\":\"7\","
        + "\"score\":1.0,\"topic\":\"<script>alert(1)</script>\"}]},\"files\":[{\"fileId\":\""
        + FILE
        + "\",\"kind\":\"ID_FRONT\",\"uploadedAt\":\"2026-01-05T01:00:00Z\"}]}";
  }

  private void caseIs(boolean mine, String status, String proposal) {
    REVIEW.responder =
        request ->
            switch (request.method() + " " + request.path().replace("/v1/cases", "")) {
              case "GET " ->
                  Upstream.Reply.json(
                      200,
                      "{\"items\":["
                          + reviewCase(mine, status, proposal)
                          + "],\"nextCursor\":null}");
              case "GET /" + CASE -> Upstream.Reply.json(200, details(mine, status, proposal));
              case "POST /" + CASE + "/identity-openings" ->
                  Upstream.Reply.json(
                      200,
                      "{\"identityNumber\":\"079000001234\",\"fullName\":\"Test Person\","
                          + "\"dateOfBirth\":\"1990-01-02\"}");
              case "POST /" + CASE + "/files/" + FILE + "/openings" ->
                  new Upstream.Reply(200, "image/png", "not-really-a-png");
              default -> Upstream.Reply.json(200, "{}");
            };
  }

  @BeforeEach
  void openCase() {
    caseIs(false, "OPEN", "null");
  }

  @Test
  void theQueueListsTheWaitingCasesWithLateMarks() {
    var page = signedIn("reviewer").get("/console/cases");

    assertThat(page.statusCode()).isEqualTo(200);
    assertThat(page.body()).contains(CASE, "HIGH", "2026-01-05 06:00 UTC", "late", "nobody");
  }

  @Test
  void eachCallCarriesTokenOfThePersonForReviewOnly() {
    signedIn("reviewer").get("/console/cases");

    assertThat(REVIEW.received)
        .allSatisfy(request ->
            assertThat(request.headers().get("authorization"))
                .isEqualTo("Bearer token-for-review"));
  }

  @Test
  void caseShowsItsFindingsWithTheNumberMaskedAndEveryValueAsText() {
    var page = signedIn("reviewer").get("/console/cases/" + CASE);

    assertThat(page.body())
        .contains("********1234", "SCREENING_MATCH", "0.93", "Take the case")
        .contains("&lt;script&gt;")
        .doesNotContain("<script", "079000001234")
        // Nothing opens before the person holds the case.
        .doesNotContain("Open the identity number", "/files/");
  }

  @Test
  void reviewerTakesCaseAndProposesReasonOfTheList() {
    Browser reviewer = signedIn("reviewer");

    var taken = reviewer.submit("/console/cases/" + CASE, "/console/cases/" + CASE + "/take", "");
    caseIs(true, "OPEN", "null");
    var proposed =
        reviewer.submit(
            "/console/cases/" + CASE,
            "/console/cases/" + CASE + "/proposal",
            "reason=suspected-fraud");

    assertThat(taken.statusCode()).isEqualTo(303);
    assertThat(proposed.statusCode()).isEqualTo(303);
    assertThat(REVIEW.to("/v1/cases/" + CASE + "/assignment")).hasSize(1);
    assertThat(REVIEW.to("/v1/cases/" + CASE + "/proposal"))
        .singleElement()
        .satisfies(request ->
            assertThat(request.body())
                .contains("\"outcome\":\"REJECT\"", "\"reason\":\"suspected-fraud\""));
  }

  @Test
  void anotherReviewerConfirmsOrSendsBack() {
    String proposal =
        "{\"outcome\":\"APPROVE\",\"reason\":\"identity-confirmed\",\"byMe\":false,"
            + "\"proposedAt\":\"2026-01-05T03:00:00Z\"}";
    caseIs(true, "PROPOSED", proposal);
    Browser reviewer = signedIn("reviewer");
    String page = "/console/cases/" + CASE;

    assertThat(reviewer.get(page).body()).contains("Confirm the proposal", "Send back");
    reviewer.submit(page, page + "/confirmation", "agreed=false");

    assertThat(REVIEW.to("/v1/cases/" + CASE + "/confirmation"))
        .singleElement()
        .satisfies(request -> assertThat(request.body()).isEqualTo("{\"agreed\":false}"));
  }

  @Test
  void whoProposedCannotConfirm() {
    String proposal =
        "{\"outcome\":\"APPROVE\",\"reason\":\"identity-confirmed\",\"byMe\":true,"
            + "\"proposedAt\":\"2026-01-05T03:00:00Z\"}";
    caseIs(false, "PROPOSED", proposal);

    var page = signedIn("reviewer").get("/console/cases/" + CASE);

    assertThat(page.body())
        .contains("Another reviewer has to confirm")
        .doesNotContain("Take the case", "Confirm the proposal");
  }

  @Test
  void openingTheNumberShowsItOnOnePageThatIsNotStoredAndClearsItself() {
    caseIs(true, "OPEN", "null");
    Browser reviewer = signedIn("reviewer");

    HttpResponse<String> opened =
        reviewer.submit("/console/cases/" + CASE, "/console/cases/" + CASE + "/identity", "");

    assertThat(opened.statusCode()).isEqualTo(200);
    assertThat(opened.body())
        .contains("079000001234", "Test Person", "1990-01-02")
        .contains("content=\"900;url=/console/cleared\"");
    assertThat(opened.headers().firstValue("Cache-Control").orElse("")).contains("no-store");
    // No address returns the value again.
    assertThat(reviewer.get("/console/cases/" + CASE + "/identity").statusCode())
        .isIn(303, 403, 404, 405);
  }

  @Test
  void anOpenedImageIsPartOfThePage() {
    caseIs(true, "OPEN", "null");

    var opened =
        signedIn("reviewer")
            .submit("/console/cases/" + CASE, "/console/cases/" + CASE + "/files/" + FILE, "");

    assertThat(opened.body()).contains("src=\"data:image/png;base64,bm90LXJlYWxseS1hLXBuZw==\"");
  }

  @Test
  void reasonThatIsNotOnTheListIsNotSent() {
    caseIs(true, "OPEN", "null");
    Browser reviewer = signedIn("reviewer");

    var answer =
        reviewer.submit(
            "/console/cases/" + CASE, "/console/cases/" + CASE + "/proposal", "reason=because");

    assertThat(answer.statusCode()).isEqualTo(400);
    assertThat(REVIEW.to("/v1/cases/" + CASE + "/proposal")).isEmpty();
  }

  @Test
  void stepThatSomeoneElseOvertookSaysSo() {
    Browser reviewer = signedIn("reviewer");
    String page = "/console/cases/" + CASE;
    String form = "_csrf=" + formToken(reviewer.get(page).body());
    REVIEW.responder =
        request -> Upstream.Reply.json(409, "{\"detail\":\"words of another service\"}");

    var answer = reviewer.post(page + "/take", form);

    assertThat(answer.statusCode()).isEqualTo(409);
    assertThat(answer.body())
        .contains("Nothing was changed")
        .doesNotContain("words of another service");
  }

  @Test
  @Tag("EXT-001")
  void anUnavailableReviewIsNamedAndTheRestStaysUp() {
    Browser reviewer = signedIn("reviewer");
    REVIEW.responder = request -> Upstream.Reply.json(503, "{}");

    var queue = reviewer.get("/console/cases");

    assertThat(queue.statusCode()).isEqualTo(503);
    assertThat(queue.headers().firstValue("Retry-After")).contains("10");
    assertThat(queue.body()).contains("unavailable");
    assertThat(reviewer.get("/console").statusCode()).isEqualTo(200);
  }
}
