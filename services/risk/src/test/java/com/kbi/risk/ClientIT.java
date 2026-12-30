package com.kbi.risk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.kbi.risk.application.model.Delivery;
import com.kbi.risk.application.port.in.CommandUseCase;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.annotation.DirtiesContext;

/** The calls to ekyc, screening and identity, and what happens when they fail. */
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ClientIT extends Stack {
  private static final String EKYC = "../../ekyc/api/openapi.yaml";
  private static final String SCREENING = "../../screening/api/openapi.yaml";
  private static final String IDENTITY = "../../identity/api/openapi.yaml";

  @Autowired CommandUseCase commands;

  @AfterEach
  void repair() {
    others().reset();
  }

  private void decideNow(Applicant applicant) {
    commands.decide(
        new Delivery(UUID.randomUUID(), applicant.application(), nextSequence()),
        UUID.randomUUID(),
        applicant.ekycCheck(),
        applicant.screeningCheck());
  }

  private static int asked(Applicant applicant) {
    return others().received(applicant.ekycCheck().toString()).size();
  }

  private boolean decided(Applicant applicant) {
    return rows("risk_decision", applicant.application()) > 0;
  }

  @Test
  @Tag("EXT-001")
  @Tag("EXT-002")
  @Tag("EXT-003")
  @Tag("EXT-004")
  @Tag("EXT-005")
  void theCallsReadTheThreeServicesWithTheirTokens() {
    Applicant applicant = applicant();

    decideNow(applicant);

    for (String path :
        List.of(
            applicant.ekycCheck().toString(),
            applicant.screeningCheck().toString(),
            "/" + applicant.application() + "/phone-owner-check")) {
      var call = others().received(path).getFirst();
      assertThat(call.method()).isEqualTo("GET");
      assertThat(call.headers().get("authorization")).isEqualTo("Bearer service-token");
    }
    assertThat(others().received("/token"))
        .allMatch(call -> call.body().contains("grant_type=client_credentials"))
        .anyMatch(call -> call.body().contains("scope=aud-ekyc"))
        .anyMatch(call -> call.body().contains("scope=aud-screening"))
        .anyMatch(call -> call.body().contains("scope=aud-identity"));
  }

  @Test
  void theStubsAnswerAsTheContractsOfTheOtherServicesSay() {
    Applicant hit = applicant(Others.Ekyc.passed(), "MATCH", "screening-watchlist");
    var nothing = new Others.Ekyc("RECAPTURE", false, true, true, null, null, null);
    Applicant empty = applicant(nothing);

    conforms(EKYC, "Check", "/v1/checks/" + hit.ekycCheck());
    conforms(EKYC, "Check", "/v1/checks/" + empty.ekycCheck());
    conforms(SCREENING, "Check", "/v1/checks/" + hit.screeningCheck());
    conforms(SCREENING, "Check", "/v1/checks/" + empty.screeningCheck());
    conforms(
        IDENTITY, "OwnerCheck", "/v1/applications/" + hit.application() + "/phone-owner-check");
  }

  private static void conforms(String contract, String schema, String path) {
    Api stub = new Api(Integer.parseInt(others().url().replaceAll(".*:", "")));
    var answer = stub.get(path, "stub");
    assertThat(Contracts.problems(contract, schema, answer.json())).as(path).isEmpty();
  }

  @Test
  @Tag("EXT-008")
  void unreadableAnswerGivesNoDecisionAndNeverAnApproval() {
    Applicant applicant = applicant();
    for (String broken :
        List.of(
            applicant.ekycCheck().toString(),
            applicant.screeningCheck().toString(),
            "phone-owner-check")) {
      others().failing.put(broken, 200);
      decideNow(applicant);
      others().reset();
    }
    var impossible = applicant(Others.Ekyc.scores(7.0, 0.02, 0.98));
    decideNow(impossible);
    Applicant odd = applicant(Others.Ekyc.passed(), "PERHAPS");
    decideNow(odd);

    assertThat(decided(applicant)).isFalse();
    assertThat(decided(impossible)).isFalse();
    assertThat(decided(odd)).isFalse();
    assertThat(events(applicant.application(), DECIDED)).isEmpty();
  }

  @Test
  @Tag("EXT-006")
  void missingCheckIsAnAnswerAndRefusalOrErrorIsNone() {
    Applicant missing = applicant();
    others().failing.put(missing.ekycCheck().toString(), 404);
    decideNow(missing);
    Applicant forbidden = applicant();
    others().failing.put(forbidden.ekycCheck().toString(), 403);
    decideNow(forbidden);

    assertThat(reasons(result(missing.application()))).containsExactly("input-ekyc-missing");
    assertThat(decided(forbidden)).isFalse();
  }

  @Test
  @Tag("EXT-007")
  @Tag("RES-008")
  void slowServiceEndsAtTheTimeLimit() {
    Applicant applicant = applicant();
    others().delayed.put(applicant.screeningCheck().toString(), 8_000L);
    Instant asked = Instant.now();

    decideNow(applicant);

    assertThat(Duration.between(asked, Instant.now()))
        .isBetween(Duration.ofSeconds(5), Duration.ofSeconds(7));
    assertThat(decided(applicant)).isFalse();
    others().reset();
    decideNow(applicant);
    assertThat(decided(applicant)).isTrue();
  }

  @Test
  @Tag("RES-005")
  @Tag("RES-006")
  void theBreakerStopsCallingFailingServiceAndTriesItAgainLater() {
    Applicant applicant = applicant();
    others().failing.put(applicant.ekycCheck().toString(), 500);
    for (int call = 0; call < 10; call++) {
      decideNow(applicant);
    }
    int calls = asked(applicant);

    decideNow(applicant);

    assertThat(asked(applicant)).isEqualTo(calls);
    others().reset();
    await()
        .atMost(Duration.ofSeconds(30))
        .pollInterval(Duration.ofSeconds(1))
        .untilAsserted(() -> {
          decideNow(applicant);
          assertThat(decided(applicant)).isTrue();
        });
  }
}
