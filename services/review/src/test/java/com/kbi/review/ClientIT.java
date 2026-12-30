package com.kbi.review;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.kbi.review.application.port.in.QueueUseCase;
import com.kbi.review.domain.Refusal;
import com.kbi.review.domain.RefusedException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.annotation.DirtiesContext;

/** The calls to risk, ekyc, screening and document, and what happens when they fail. */
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ClientIT extends Stack {
  @Autowired QueueUseCase queue;

  @AfterEach
  void repair() {
    others().reset();
  }

  private void details(String caseId) {
    queue.details(UUID.fromString(caseId));
  }

  private void unavailable(String caseId) {
    assertThatThrownBy(() -> details(caseId))
        .isInstanceOfSatisfying(
            RefusedException.class,
            refused -> assertThat(refused.refusal()).isEqualTo(Refusal.UNAVAILABLE));
  }

  private static List<Others.Request> of(Applicant applicant) {
    return others().requests.stream()
        .filter(request -> request.path().contains(applicant.decision().toString()))
        .toList();
  }

  @Test
  @Tag("EXT-001")
  @Tag("EXT-002")
  @Tag("EXT-003")
  @Tag("EXT-004")
  @Tag("EXT-005")
  void theCallsReadTheFourServicesWithTheirTokens() {
    Applicant applicant = applicant("screening-match");
    String caseId = open(applicant);
    claim(caseId, rita());

    details(caseId);
    api().post("/v1/cases/" + caseId + "/identity-openings", rita(), "");

    for (String path :
        List.of(
            applicant.decision().toString(),
            "/v1/checks/",
            "/" + applicant.application() + "/files",
            "/content")) {
      var call = others().received(path).getLast();
      assertThat(call.method()).isEqualTo("GET");
      assertThat(call.headers().get("authorization")).isEqualTo("Bearer service-token");
    }
    assertThat(others().received("/token"))
        .allMatch(call -> call.body().contains("grant_type=client_credentials"))
        .anyMatch(call -> call.body().contains("scope=aud-risk"))
        .anyMatch(call -> call.body().contains("scope=aud-ekyc"))
        .anyMatch(call -> call.body().contains("scope=aud-screening"))
        .anyMatch(call -> call.body().contains("scope=aud-document"));
  }

  @Test
  void theStubsAnswerAsTheContractsOfTheOtherServicesSay() {
    Applicant applicant = applicant("screening-match");
    final String base = "/v1/applications/" + applicant.application() + "/files";
    String decision = "/v1/decisions/" + applicant.decision();
    Api stub = new Api(Integer.parseInt(others().url().replaceAll(".*:", "")));
    var risk = stub.get(decision, "stub").json();

    conforms("risk", "Decision", risk);
    conforms(
        "ekyc",
        "Check",
        stub.get("/v1/checks/" + risk.get("inputs").get("ekyc").get("checkId").asString(), "stub")
            .json());
    conforms(
        "screening",
        "Check",
        stub.get(
                "/v1/checks/" + risk.get("inputs").get("screening").get("checkId").asString(),
                "stub")
            .json());
    conforms("document", "FileList", stub.get(base, "stub").json());
    String wanted =
        Events.JSON.writeValueAsString(
            Map.of(
                "applicationId",
                applicant.application().toString(),
                "fileId",
                applicant.chip().toString()));
    conforms("document", "Grant", stub.post("/v1/read-grants", "stub", wanted).json());
  }

  private static void conforms(
      String service, String schema, tools.jackson.databind.JsonNode answer) {
    assertThat(Contracts.problems("../../" + service + "/api/openapi.yaml", schema, answer))
        .as(answer.toString())
        .isEmpty();
  }

  @Test
  @Tag("EXT-008")
  void anUnreadableAnswerIsNoAnswer() {
    Applicant applicant = applicant();
    String caseId = open(applicant);
    for (String broken : List.of(applicant.decision().toString(), "/v1/checks/", "/files")) {
      others().failing.put(broken, 200);
      unavailable(caseId);
      others().reset();
    }
    Applicant unopened = applicant();
    others().findings.put(unopened.decision().toString(), "{\"outcome\":");

    // Commands are read in their order, so the next one is stored after this one was dropped.
    Events.publish(REQUESTED, request(unopened, UUID.randomUUID()));
    open(applicant());

    assertThat(rows("review_case", unopened.application())).isZero();
  }

  @Test
  @Tag("EXT-006")
  void missingCheckIsAnAnswerAndRefusalOrErrorIsNone() {
    String caseId = open(applicant());

    others().failing.put("/v1/checks/", 404);
    var found = queue.details(UUID.fromString(caseId));
    assertThat(found.ekyc()).isNull();
    assertThat(found.screening()).isNull();
    for (int status : new int[] {403, 500}) {
      others().failing.put("/v1/checks/", status);
      unavailable(caseId);
    }
  }

  @Test
  @Tag("EXT-007")
  @Tag("RES-008")
  void slowServiceEndsAtTheTimeLimit() {
    String caseId = open(applicant());
    details(caseId);
    others().delayed.put("/files", 8_000L);
    Instant asked = Instant.now();

    unavailable(caseId);

    assertThat(Duration.between(asked, Instant.now()))
        .isBetween(Duration.ofSeconds(5), Duration.ofSeconds(7));
    others().reset();
    details(caseId);
  }

  @Test
  @Tag("RESOURCE-003")
  void theConnectionsToTheServicesAreReused() {
    Applicant applicant = applicant();
    String caseId = open(applicant);

    for (int read = 0; read < 10; read++) {
      details(caseId);
    }

    var calls = of(applicant);
    assertThat(calls).hasSizeGreaterThanOrEqualTo(11);
    assertThat(calls.stream().map(Others.Request::connection).distinct().count())
        .isLessThan(calls.size() / 2);
  }

  @Test
  @Tag("RES-005")
  @Tag("RES-006")
  void theBreakerStopsCallingFailingServiceAndTriesItAgainLater() {
    Applicant applicant = applicant();
    String caseId = open(applicant);
    others().failing.put(applicant.decision().toString(), 500);
    for (int call = 0; call < 20; call++) {
      unavailable(caseId);
    }
    int calls = of(applicant).size();

    unavailable(caseId);

    assertThat(of(applicant)).hasSize(calls);
    others().reset();
    await()
        .atMost(Duration.ofSeconds(30))
        .pollInterval(Duration.ofSeconds(1))
        .ignoreExceptions()
        .until(() -> {
          details(caseId);
          return true;
        });
  }
}
