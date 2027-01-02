package com.kbi.review;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.kbi.review.application.port.in.LatenessUseCase;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

/** A case from the command of onboarding to the result that two people agreed on. */
class ReviewIT extends Stack {
  @Autowired LatenessUseCase lateness;
  @Autowired MeterRegistry metrics;

  @AfterEach
  void repair() {
    others().reset();
  }

  /** Every case that waits, as the queue hands it out page by page. */
  private List<JsonNode> waiting(int limit) {
    var found = new ArrayList<JsonNode>();
    String cursor = "";
    while (true) {
      var page = api().get("/v1/cases?limit=" + limit + cursor, rita()).json();
      page.get("items").forEach(found::add);
      JsonNode next = page.path("nextCursor");
      if (next.isMissingNode() || next.isNull()) {
        return found;
      }
      cursor = "&cursor=" + next.asString();
    }
  }

  private static int position(List<JsonNode> cases, String caseId) {
    return cases.stream().map(found -> found.get("caseId").asString()).toList().indexOf(caseId);
  }

  private JsonNode details(String caseId) {
    return api().get("/v1/cases/" + caseId, rita()).json();
  }

  @Test
  @Tag("IDEM-001")
  void twoPeopleDecideAndOnboardingIsToldOnce() {
    Applicant applicant = applicant("face-uncertain", "image-doubtful");
    UUID command = UUID.randomUUID();
    publish(REQUESTED, request(applicant, command));
    String caseId = caseOf(applicant.application());

    assertThat(claim(caseId, rita()).json().get("mine").asBoolean()).isTrue();
    var proposed = propose(caseId, rita(), "APPROVE", "identity-confirmed");
    assertThat(proposed.status()).as(proposed.body()).isEqualTo(200);
    assertThat(proposed.json().get("status").asString()).isEqualTo("PROPOSED");
    assertThat(proposed.json().get("assigned").asBoolean()).isFalse();
    assertThat(proposed.json().get("proposal").get("byMe").asBoolean()).isTrue();
    assertThat(events(applicant.application(), DECIDED)).isEmpty();
    claim(caseId, minh());
    var confirmed = confirm(caseId, minh(), true);

    assertThat(confirmed.json().get("status").asString()).isEqualTo("DECIDED");
    JsonNode result = result(applicant.application());
    assertThat(result.get("commandId").asString()).isEqualTo(command.toString());
    assertThat(result.get("outcome").asString()).isEqualTo("APPROVE");
    assertThat(reasons(result)).containsExactly("identity-confirmed");
    assertThat(
            Contracts.problems(
                "asyncapi.yaml",
                "ReviewCaseDecided",
                Events.JSON.readTree(events(applicant.application(), DECIDED).getLast())))
        .isEmpty();
    assertThat(audited(applicant.application()))
        .containsExactly(
            "case-opened", "case-assigned", "case-proposed", "case-assigned", "case-decided");
    assertThat(events(applicant.application(), "review.audit-recorded.v1"))
        .filteredOn(event -> event.contains("case-proposed"))
        .allMatch(event -> event.contains("\"actor\":\"rita\""));
    assertThat(position(waiting(100), caseId)).isNegative();
    assertThat(claim(caseId, rita()).status()).isEqualTo(409);

    // Onboarding sends the command again: the same result, not another case.
    publish(REQUESTED, request(applicant, command));

    assertThat(events(applicant.application(), DECIDED)).hasSize(2);
    assertThat(rows("review_case", applicant.application())).isEqualTo(1);
  }

  @Test
  void theProposerNeverConfirmsAndDisagreementOpensTheCaseAgain() {
    Applicant applicant = applicant();
    String caseId = open(applicant);
    assertThat(propose(caseId, rita(), "REJECT", "suspected-fraud").status()).isEqualTo(409);
    claim(caseId, rita());
    assertThat(claim(caseId, rita()).status()).isEqualTo(200);
    assertThat(claim(caseId, minh()).status()).isEqualTo(409);
    assertThat(propose(caseId, minh(), "REJECT", "suspected-fraud").status()).isEqualTo(409);
    assertThat(confirm(caseId, rita(), true).status()).isEqualTo(409);
    propose(caseId, rita(), "REJECT", "suspected-fraud");

    assertThat(claim(caseId, rita()).status()).isEqualTo(403);
    assertThat(confirm(caseId, rita(), true).status()).isEqualTo(403);
    assertThat(confirm(caseId, minh(), true).status()).isEqualTo(409);
    claim(caseId, minh());
    assertThat(propose(caseId, minh(), "APPROVE", "identity-confirmed").status()).isEqualTo(409);
    var back = confirm(caseId, minh(), false);

    assertThat(back.json().get("status").asString()).isEqualTo("OPEN");
    assertThat(back.json().path("proposal").isNull()).isTrue();
    assertThat(events(applicant.application(), DECIDED)).isEmpty();
    assertThat(audited(applicant.application())).endsWith("case-sent-back");
    // The case takes a new proposal, now from the second person.
    claim(caseId, minh());
    propose(caseId, minh(), "MORE_INFORMATION", "image-unreadable");
    claim(caseId, rita());
    confirm(caseId, rita(), true);
    assertThat(result(applicant.application()).get("outcome").asString())
        .isEqualTo("MORE_INFORMATION");
    assertThat(rows("review_case", applicant.application())).isEqualTo(1);
  }

  @Test
  void whoHoldsCaseCanPutItBack() {
    String caseId = open(applicant());
    claim(caseId, rita());

    assertThat(api().send("DELETE", path(caseId), minh(), null, "application/json").status())
        .isEqualTo(409);
    var released = api().send("DELETE", path(caseId), rita(), null, "application/json");

    assertThat(released.json().get("assigned").asBoolean()).isFalse();
    assertThat(claim(caseId, minh()).status()).isEqualTo(200);
  }

  private static String path(String caseId) {
    return "/v1/cases/" + caseId + "/assignment";
  }

  @Test
  void theReasonMustFitTheOutcome() {
    String caseId = open(applicant());
    claim(caseId, rita());

    assertThat(propose(caseId, rita(), "APPROVE", "suspected-fraud").status()).isEqualTo(422);
    assertThat(propose(caseId, rita(), "APPROVE", "because-i-say-so").status()).isEqualTo(422);
    assertThat(propose(caseId, rita(), "OPEN", "identity-confirmed").status()).isEqualTo(400);
  }

  @Test
  @Tag("API-008")
  @Tag("API-009")
  void theMostUrgentAndTheOldestCasesComeFirst() {
    String older = open(applicant());
    String newer = open(applicant());
    String screened = open(applicant("screening-match"));

    List<JsonNode> queue = waiting(2);

    assertThat(position(queue, screened)).isLessThan(position(queue, older));
    assertThat(position(queue, older)).isNotNegative().isLessThan(position(queue, newer));
    assertThat(queue.stream().map(found -> found.get("caseId").asString()).distinct().count())
        .isEqualTo(queue.size());
    assertThat(queue.get(position(queue, screened)).get("priority").asString()).isEqualTo("HIGH");
  }

  @Test
  void theDetailsShowTheFindingsAndNoValueOfTheApplicant() {
    Applicant applicant = applicant("screening-match");
    String caseId = open(applicant);

    var answer = api().get("/v1/cases/" + caseId, rita());

    assertThat(Contracts.problems("openapi.yaml", "Details", answer.json())).isEmpty();
    JsonNode details = answer.json();
    assertThat(details.get("identityNumber").asString()).isEqualTo("************");
    assertThat(details.get("risk").get("reasonCodes").get(0).asString())
        .isEqualTo("screening-match");
    assertThat(details.get("ekyc").get("faceMatchScore").asDouble()).isEqualTo(0.97);
    assertThat(details.get("screening").get("matches")).hasSize(1);
    assertThat(details.get("files")).hasSize(2);
    assertThat(answer.body()).doesNotContain("001090000001").doesNotContain("NGUYEN");
    assertThat(others().received("/v1/read-grants"))
        .noneMatch(request -> request.body().contains(applicant.application().toString()));
  }

  @Test
  void anOpenedValueIsShownToTheHolderAloneAndIsAuditedEachTime() {
    Applicant applicant = applicant();
    String caseId = open(applicant);
    String identity = "/v1/cases/" + caseId + "/identity-openings";
    final String selfie = "/v1/cases/" + caseId + "/files/" + applicant.selfie() + "/openings";
    assertThat(api().post(identity, rita(), "").status()).isEqualTo(409);
    claim(caseId, rita());
    assertThat(api().post(identity, minh(), "").status()).isEqualTo(409);
    assertThat(api().post(selfie, minh(), "").status()).isEqualTo(409);
    assertThat(audited(applicant.application())).doesNotContain("identity-opened");

    var number = api().post(identity, rita(), "");
    var image = api().post(selfie, rita(), "");
    var again = api().post(selfie, rita(), "");

    assertThat(number.json().get("identityNumber").asString()).isEqualTo("001090000001");
    assertThat(Contracts.problems("openapi.yaml", "Identity", number.json())).isEmpty();
    assertThat(number.header("Cache-Control")).contains("no-store");
    assertThat(image.status()).isEqualTo(200);
    assertThat(image.header("Content-Type")).isEqualTo("image/jpeg");
    assertThat(image.header("X-Content-Type-Options")).isEqualTo("nosniff");
    assertThat(again.status()).isEqualTo(200);
    assertThat(audited(applicant.application()))
        .containsExactly(
            "case-opened", "case-assigned", "identity-opened", "file-opened", "file-opened");
    var grants =
        others().received("/v1/read-grants").stream()
            .filter(request -> request.body().contains(applicant.application().toString()))
            .toList();
    assertThat(grants)
        .hasSize(3)
        .allMatch(request -> request.body().contains("\"reader\":\"review\""));
    assertThat(events(applicant.application(), "review.audit-recorded.v1"))
        .noneMatch(event -> event.contains("001090000001") || event.contains("NGUYEN"));
  }

  @Test
  void fileOfAnotherApplicationIsNotOpened() {
    Applicant other = applicant();
    String caseId = open(applicant());
    claim(caseId, rita());

    var answer =
        api().post("/v1/cases/" + caseId + "/files/" + other.selfie() + "/openings", rita(), "");

    assertThat(answer.status()).isEqualTo(404);
  }

  @Test
  void chipFileCapturedBeforeTheDataGroupsIsStillShown() {
    Applicant applicant = applicant();
    others().applicantFiles(applicant.application(), Stack.PERSONAL);
    String caseId = open(applicant);
    claim(caseId, rita());

    var shown = api().post("/v1/cases/" + caseId + "/identity-openings", rita(), "");

    assertThat(shown.json().get("fullName").asString()).isEqualTo("NGUYEN VAN TEST");
  }

  @Test
  void brokenChipDataAreUnreadableAndNoContentLeavesWithoutAnAuditEntry() {
    Applicant applicant = applicant();
    others().applicantFiles(applicant.application(), "not json");
    String caseId = open(applicant);
    claim(caseId, rita());
    String identity = "/v1/cases/" + caseId + "/identity-openings";

    assertThat(api().post(identity, rita(), "").status()).isEqualTo(422);
    others().failing.put("/content", 503);

    assertThat(api().post(identity, rita(), "").status()).isEqualTo(503);
    // The attempts are on record, whether or not anything was shown.
    assertThat(audited(applicant.application())).filteredOn("identity-opened"::equals).hasSize(2);
  }

  @Test
  void whileRiskCannotBeReadNoCaseIsOpened() {
    Applicant applicant = applicant();
    UUID command = UUID.randomUUID();
    others().failing.put(applicant.decision().toString(), 503);

    // Commands are read in their order, so the next one is stored after this one was dropped.
    Events.publish(REQUESTED, request(applicant, command));
    open(applicant());

    assertThat(rows("review_case", applicant.application())).isZero();
    others().reset();
    publish(REQUESTED, request(applicant, command));
    assertThat(rows("review_case", applicant.application())).isEqualTo(1);
  }

  @Test
  void caseWithoutDecisionOrWithDecisionOfAnotherHasNoRiskReasons() {
    Applicant other = applicant("screening-match");
    UUID without = UUID.randomUUID();
    UUID foreign = UUID.randomUUID();

    publish(REQUESTED, request(without, UUID.randomUUID(), null));
    publish(REQUESTED, request(foreign, UUID.randomUUID(), other.decision()));

    for (UUID application : List.of(without, foreign)) {
      JsonNode details = details(caseOf(application));
      assertThat(details.get("reviewCase").get("priority").asString()).isEqualTo("NORMAL");
      assertThat(details.get("reviewCase").get("riskReasons")).isEmpty();
      assertThat(details.path("risk").isNull()).isTrue();
    }
  }

  @Test
  void anApplicationThatEndsLeavesTheQueue() {
    Applicant draft = applicant();
    Applicant cancelled = applicant();
    final String waits = open(draft);
    String closed = open(cancelled);
    claim(closed, rita());

    publish(STATUS, statusChanged(draft.application(), "DRAFT", nextSequence()));
    publish(STATUS, statusChanged(cancelled.application(), "CANCELLED", nextSequence()));

    List<JsonNode> queue = waiting(100);
    assertThat(position(queue, waits)).isNotNegative();
    assertThat(position(queue, closed)).isNegative();
    assertThat(audited(cancelled.application())).endsWith("case-closed");
    assertThat(claim(closed, minh()).status()).isEqualTo(409);
  }

  @Test
  void casesPastTheirDueTimeAreCounted() {
    String caseId = open(applicant());
    owner()
        .sql(
            "update review_case set due_at = now() - interval '1 minute' where case_id = cast(:id"
                + " as uuid)")
        .param("id", caseId)
        .update();

    lateness.measureLateness();

    await()
        .atMost(Duration.ofSeconds(10))
        .untilAsserted(() ->
            assertThat(metrics.get("kbi.review.cases.late").gauge().value())
                .isGreaterThanOrEqualTo(1));
  }
}
