package com.kbi.ekyc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.kbi.ekyc.application.model.Delivery;
import com.kbi.ekyc.application.port.in.CommandUseCase;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.annotation.DirtiesContext;
import tools.jackson.databind.JsonNode;

/** The calls to the application and integration services, and what happens when they fail. */
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ClientIT extends Stack {
  private static final String APPLICATION = "../../application/api/openapi.yaml";
  private static final String DOCUMENT = "../../document/api/openapi.yaml";
  private static final String INTEGRATION = "../../integration/api/openapi.yaml";

  @Autowired CommandUseCase commands;

  @AfterEach
  void repair() {
    others().reset();
  }

  private void checkNow(UUID application) {
    commands.check(
        new Delivery(UUID.randomUUID(), application, nextSequence()),
        UUID.randomUUID(),
        Instant.parse("2026-12-29T03:00:00Z"));
  }

  private static int listings(UUID application) {
    return others().received("/" + application + "/files").size();
  }

  private static JsonNode sent(String fragment) {
    return Events.JSON.readTree(others().received(fragment).getLast().body());
  }

  @Test
  @Tag("EXT-001")
  @Tag("EXT-002")
  @Tag("EXT-003")
  @Tag("EXT-004")
  @Tag("EXT-005")
  void theCallsCarryTheTokenAndTheBodiesOfTheContracts() {
    Applicant applicant = applicant();

    checkNow(applicant.application());

    var files = others().received("/" + applicant.application() + "/files").getFirst();
    assertThat(files.method()).isEqualTo("GET");
    assertThat(files.headers().get("authorization")).isEqualTo("Bearer service-token");
    assertThat(Contracts.problems(DOCUMENT, "GrantRequest", sent("/v1/read-grants"))).isEmpty();
    var data = others().received("/data-versions").getLast();
    assertThat(data.headers().get("idempotency-key")).startsWith("ekyc:");
    assertThat(data.headers().get("content-type")).isEqualTo("application/json");
    assertThat(Contracts.problems(APPLICATION, "DataChange", sent("/data-versions"))).isEmpty();
    assertThat(Contracts.problems(INTEGRATION, "VerifyChipRequest", sent("chip-verifications")))
        .isEmpty();
    assertThat(Contracts.problems(INTEGRATION, "ReadIdentityRequest", sent("identity-data")))
        .isEmpty();
    assertThat(Contracts.problems(INTEGRATION, "ExtractTextRequest", sent("text-extractions")))
        .isEmpty();
    assertThat(Contracts.problems(INTEGRATION, "MatchFacesRequest", sent("face-matches")))
        .isEmpty();
    assertThat(Contracts.problems(INTEGRATION, "DetectAttackRequest", sent("attack-detections")))
        .isEmpty();
    assertThat(others().received("/token"))
        .allMatch(call -> call.body().contains("grant_type=client_credentials"))
        .anyMatch(call -> call.body().contains("scope=aud-integration"))
        .anyMatch(call -> call.body().contains("scope=aud-application"))
        .anyMatch(call -> call.body().contains("scope=aud-document"));
  }

  @Test
  @Tag("EXT-008")
  void unreadableAnswerIsNeverReadAsPassed() {
    Applicant applicant = applicant();
    for (String broken : List.of("chip-verifications", "identity-data", "face-matches")) {
      others().failing.put(broken, 200);
      checkNow(applicant.application());
      others().reset();
    }
    others().likeness = 7;
    checkNow(applicant.application());

    assertThat(rows("ekyc_check", applicant.application())).isZero();
    assertThat(events(applicant.application(), COMPLETED)).isEmpty();
  }

  @Test
  void theStubsAnswerAsTheContractsOfTheOtherServicesSay() {
    Applicant applicant = applicant();

    checkNow(applicant.application());

    String application = "/v1/applications/" + applicant.application();
    conforms(DOCUMENT, "FileList", "GET", application + "/files?limit=100", "");
    conforms(APPLICATION, "ConsentPage", "GET", application + "/consents?limit=100", "");
    conforms(APPLICATION, "DataVersion", "POST", application + "/data-versions", "{}");
    String grant = "{\"applicationId\":\"" + applicant.application() + "\"}";
    conforms(DOCUMENT, "Grant", "POST", "/v1/read-grants", grant);
    String integration = "/v1/national-id/";
    conforms(INTEGRATION, "VerifyChipResult", "POST", integration + "chip-verifications", "{}");
    conforms(INTEGRATION, "ReadIdentityResult", "POST", integration + "identity-data", "{}");
    String vendor = "/v1/ekyc-vendor/";
    conforms(INTEGRATION, "ExtractTextResult", "POST", vendor + "text-extractions", "{}");
    conforms(INTEGRATION, "MatchFacesResult", "POST", vendor + "face-matches", "{}");
    conforms(INTEGRATION, "DetectAttackResult", "POST", vendor + "attack-detections", "{}");
  }

  private static void conforms(
      String contract, String schema, String method, String path, String body) {
    Api stub = new Api(Integer.parseInt(others().url().replaceAll(".*:", "")));
    var answer = stub.send(method, path, "stub", body, "application/json");
    assertThat(Contracts.problems(contract, schema, answer.json())).as(path).isEmpty();
  }

  @Test
  @Tag("EXT-006")
  void refusedImagesAreUnreadableDeclinedSearchesAreAnswersAndOtherErrorsAreNone() {
    others().failing.put("text-extractions", 422);
    Applicant unreadable = applicant();
    checkNow(unreadable.application());
    others().reset();
    others().declined = "identity-data";
    Applicant unknown = applicant();
    checkNow(unknown.application());
    others().reset();
    others().failing.put("face-matches", 403);
    Applicant unanswered = applicant();
    checkNow(unanswered.application());

    assertThat(reasons(result(unreadable.application()))).containsExactly("capture-unreadable");
    assertThat(reasons(result(unknown.application()))).containsExactly("identity-not-found");
    assertThat(events(unanswered.application(), COMPLETED)).isEmpty();
  }

  @Test
  @Tag("EXT-007")
  @Tag("RES-008")
  void slowServiceEndsAtTheTimeLimit() {
    Applicant applicant = applicant();
    others().delayed.put("chip-verifications", 17_000L);
    Instant asked = Instant.now();

    checkNow(applicant.application());

    assertThat(Duration.between(asked, Instant.now()))
        .isBetween(Duration.ofSeconds(14), Duration.ofSeconds(16));
    assertThat(rows("ekyc_check", applicant.application())).isZero();
    others().reset();
    checkNow(applicant.application());
    assertThat(events(applicant.application(), COMPLETED)).hasSize(1);
  }

  @Test
  @Tag("RES-005")
  @Tag("RES-006")
  void theBreakerStopsCallingFailingServiceAndTriesItAgainLater() {
    Applicant applicant = applicant();
    UUID application = applicant.application();
    others().failing.put("/files", 500);
    for (int call = 0; call < 10; call++) {
      checkNow(application);
    }
    int calls = listings(application);

    checkNow(application);

    assertThat(listings(application)).isEqualTo(calls);
    others().reset();
    await()
        .atMost(Duration.ofSeconds(30))
        .pollInterval(Duration.ofSeconds(1))
        .untilAsserted(() -> {
          checkNow(application);
          assertThat(rows("ekyc_check", application)).isPositive();
        });
  }
}
