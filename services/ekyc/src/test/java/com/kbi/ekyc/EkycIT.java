package com.kbi.ekyc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import io.micrometer.core.instrument.MeterRegistry;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

/** The eKYC check of PRD-001 FR-023 to FR-025 and FR-040, against the contracts of the others. */
class EkycIT extends Stack {
  @Autowired MeterRegistry metrics;

  @AfterEach
  void repair() {
    others().reset();
  }

  private double postponed() {
    var counter = metrics.find("kbi.ekyc.checks.postponed").counter();
    return counter == null ? 0 : counter.count();
  }

  private static String outcome(JsonNode result) {
    return result.get("outcome").asString();
  }

  private JsonNode details(JsonNode result) {
    return api().get("/v1/checks/" + result.get("checkId").asString(), risk()).json();
  }

  private static List<Others.Request> asked(String operation, UUID application) {
    return others().received(operation).stream()
        .filter(request -> request.body().contains(application.toString()))
        .toList();
  }

  private static List<String> posted(UUID application) {
    return others().received("/v1/applications/" + application + "/data-versions").stream()
        .map(Others.Request::body)
        .toList();
  }

  @Test
  @Tag("FLOW-001")
  @Tag("FLOW-003")
  @Tag("CONTRACT-005")
  void genuineCapturePassesAndTheChipDataBecomesTheApplicantsData() {
    Applicant applicant = applicant();

    JsonNode result = check(applicant.application());

    assertThat(outcome(result)).isEqualTo("PASSED");
    assertThat(reasons(result)).isEmpty();
    assertThat(posted(applicant.application()))
        .singleElement()
        .asString()
        .contains("\"source\":\"CHIP\"", "\"identityNumber\":\"001090000001\"");
    assertThat(audited(applicant.application())).containsExactly("applicant-checked");
    var event = Events.JSON.readTree(events(applicant.application(), COMPLETED).getFirst());
    assertThat(Contracts.problems("asyncapi.yaml", "EkycCheckCompleted", event)).isEmpty();
  }

  @Test
  @Tag("FLOW-003")
  void detailsHoldScoresThresholdsAndModelVersionsAndNoData() {
    JsonNode result = check(applicant().application());

    JsonNode details = details(result);

    JsonNode evidence = details.get("evidence");
    assertThat(evidence.get("faceMatchScore").asDouble()).isEqualTo(0.97);
    assertThat(evidence.get("attackScore").asDouble()).isEqualTo(0.02);
    assertThat(evidence.get("thresholds").get("facePass").asDouble()).isEqualTo(0.8);
    assertThat(evidence.get("modelVersions").valueStream().map(JsonNode::asString))
        .containsExactly("ocr-1", "pad-1", "face-1");
    assertThat(evidence.get("adult").asBoolean()).isTrue();
    assertThat(evidence.get("citizen").asBoolean()).isTrue();
    assertThat(details.get("policyVersion").asString()).isEqualTo("2026-12-1");
    assertThat(details.toString()).doesNotContain("NGUYEN", "001090000001", "1990-01-01");
  }

  @Test
  @Tag("FLOW-004")
  void changedChipDifferentFaceAndReplayedVideoAskForNewCapturesAndTheThirdFails() {
    Applicant applicant = applicant();
    others().authentic = false;
    final JsonNode first = check(applicant.application());
    others().authentic = true;
    others().likeness = 0.2;
    final JsonNode second = check(applicant.application());
    others().likeness = 0.97;
    others().attack = 0.9;

    JsonNode third = check(applicant.application());

    assertThat(outcome(first)).isEqualTo("RECAPTURE");
    assertThat(reasons(first)).containsExactly("chip-not-authentic");
    assertThat(outcome(second)).isEqualTo("RECAPTURE");
    assertThat(reasons(second)).containsExactly("face-mismatch");
    assertThat(outcome(third)).isEqualTo("FAILED");
    assertThat(reasons(third)).containsExactly("presentation-attack");
    assertThat(rows("capture_attempt", applicant.application())).isEqualTo(3);
    assertThat(posted(applicant.application())).isEmpty();
    others().reset();
    assertThat(outcome(check(applicant.application()))).isEqualTo("FAILED");
  }

  @Test
  void expiredCardMismatchedTextAndUnknownNumberDoNotPass() {
    assertThat(
            reasons(check(applicant(Others.chip("1990-01-01", "VNM", "2020-01-01")).application())))
        .containsExactly("document-expired");
    others().printedName = "TRAN THI B";
    assertThat(reasons(check(applicant().application()))).containsExactly("card-text-mismatch");
    others().reset();
    others().registeredName = "TRAN THI B";
    assertThat(reasons(check(applicant().application()))).containsExactly("national-id-mismatch");
    others().reset();
    others().declined = "identity-data";
    assertThat(reasons(check(applicant().application()))).containsExactly("identity-not-found");
  }

  @Test
  void uncertainScoresWithoutConsentAreInconclusive() {
    others().likeness = 0.7;
    others().attack = 0.5;
    others().confidence = 0.5;
    Applicant applicant = applicant(new Others.Capture(Others.chip(), false, Others.ALL_KINDS));

    JsonNode result = check(applicant.application());

    assertThat(outcome(result)).isEqualTo("INCONCLUSIVE");
    assertThat(reasons(result))
        .containsExactly(
            "national-id-not-consented",
            "card-text-uncertain",
            "liveness-uncertain",
            "face-match-uncertain");
    assertThat(posted(applicant.application())).hasSize(1);
    assertThat(others().received("identity-data"))
        .noneMatch(request -> request.body().contains(applicant.application().toString()));
  }

  @Test
  void ageAndCitizenshipAreReportedForTheRiskRulesToJudge() {
    Applicant child = applicant(Others.chip("2015-01-01", "VNM", "2040-01-01"));
    Applicant foreigner = applicant(Others.chip("1990-01-01", "FRA", "2040-01-01"));

    JsonNode young = details(check(child.application()));
    others().reset();
    JsonNode abroad = details(check(foreigner.application()));

    assertThat(young.get("evidence").get("adult").asBoolean()).isFalse();
    assertThat(abroad.get("evidence").get("citizen").asBoolean()).isFalse();
  }

  @Test
  @Tag("FLOW-004")
  void changedDataGroupUnderGenuineSecurityObjectDoesNotPassAndNothingOfItIsUsed() {
    String signed = Others.personal("1990-01-01", "VNM", "2040-01-01");
    String object = Others.securityObject(Others.groups(signed, Others.PORTRAIT));
    byte[] face = "another-face".getBytes(StandardCharsets.UTF_8);
    String otherNumber =
        signed.replace(
            "\"identityNumber\": \"001090000001\"", "\"identityNumber\": \"001090000002\"");
    String otherName = signed.replace("NGUYEN VAN TEST", "TRAN THI B");

    for (var groups :
        List.of(
            Others.groups(otherNumber, Others.PORTRAIT),
            Others.groups(otherName, Others.PORTRAIT),
            Others.groups(signed, face),
            Map.of(13, signed.getBytes(StandardCharsets.UTF_8)),
            Map.of(2, Others.PORTRAIT))) {
      Applicant applicant = applicant(Others.chipFile(object, groups));

      assertThat(reasons(check(applicant.application()))).containsExactly("chip-data-changed");
      assertThat(posted(applicant.application())).isEmpty();
      assertThat(asked("identity-data", applicant.application())).isEmpty();
    }
  }

  @Test
  void portraitFileThatIsNotTheOneOfTheChipDoesNotPass() {
    others().portraitFile = "another-face".getBytes(StandardCharsets.UTF_8);
    Applicant applicant = applicant();

    JsonNode result = check(applicant.application());

    assertThat(reasons(result)).containsExactly("portrait-not-from-chip");
    assertThat(posted(applicant.application())).isEmpty();
    assertThat(asked("face-matches", applicant.application())).isEmpty();
  }

  @Test
  void chipFileWithoutDataGroupsAsksForNewCaptureWithoutCountingAnAttempt() {
    String old =
        Others.personal("1990-01-01", "VNM", "2040-01-01")
            .replace("\"2040-01-01\"}", "\"2040-01-01\", \"securityObject\": \"c2lnbmVk\"}");
    Applicant applicant = applicant(old);

    JsonNode result = check(applicant.application());

    assertThat(reasons(result)).containsExactly("capture-missing");
    assertThat(rows("capture_attempt", applicant.application())).isZero();
  }

  @Test
  void missingCaptureAsksForItWithoutCountingAnAttempt() {
    Applicant applicant =
        applicant(new Others.Capture(Others.chip(), true, List.of("ID_FRONT", "CHIP")));

    for (int again = 0; again < 4; again++) {
      JsonNode result = check(applicant.application());
      assertThat(outcome(result)).isEqualTo("RECAPTURE");
      assertThat(reasons(result)).containsExactly("capture-missing");
    }
    assertThat(rows("capture_attempt", applicant.application())).isZero();
  }

  @Test
  void unreadableChipAndRefusedImagesCountAsCaptures() {
    Applicant broken = applicant("{\"documentNumber\": 1}");
    assertThat(reasons(check(broken.application()))).containsExactly("capture-unreadable");
    assertThat(rows("capture_attempt", broken.application())).isEqualTo(1);
    others().failing.put("text-extractions", 422);
    Applicant refused = applicant();

    assertThat(reasons(check(refused.application()))).containsExactly("capture-unreadable");
  }

  @Test
  @Tag("IDEM-001")
  @Tag("IDEM-003")
  @Tag("FLOW-007")
  void commandSentAgainIsAnsweredWithTheStoredResult() {
    Applicant applicant = applicant();
    UUID command = UUID.randomUUID();
    publish(REQUESTED, request(applicant.application(), command));
    final int calls = others().received("face-matches").size();
    String first = result(applicant.application()).get("checkId").asString();

    publish(REQUESTED, request(applicant.application(), command));

    assertThat(events(applicant.application(), COMPLETED)).hasSize(2);
    assertThat(result(applicant.application()).get("checkId").asString()).isEqualTo(first);
    assertThat(rows("ekyc_check", applicant.application())).isEqualTo(1);
    assertThat(others().received("face-matches")).hasSize(calls);
  }

  @Test
  @Tag("IDEM-005")
  void theSameCommandWithOtherCapturesKeepsItsFirstResult() {
    Applicant applicant = applicant();
    UUID command = UUID.randomUUID();
    publish(REQUESTED, request(applicant.application(), command));
    others().likeness = 0.2;

    publish(REQUESTED, request(applicant.application(), command));

    assertThat(outcome(result(applicant.application()))).isEqualTo("PASSED");
    assertThat(rows("ekyc_check", applicant.application())).isEqualTo(1);
  }

  @Test
  @Tag("FLOW-004")
  @Tag("IDEM-006")
  @Tag("RESOURCE-003")
  void checkThatCannotBeDoneGivesNoResultAndIsDoneWhenAskedAgain() {
    Applicant applicant = applicant();
    UUID command = UUID.randomUUID();
    final double before = postponed();
    others().failing.put("face-matches", 503);

    Events.publish(REQUESTED, request(applicant.application(), command));
    await().atMost(Duration.ofSeconds(30)).until(() -> postponed() > before);

    assertThat(events(applicant.application(), COMPLETED)).isEmpty();
    assertThat(rows("ekyc_check", applicant.application())).isZero();
    others().reset();
    publish(REQUESTED, request(applicant.application(), command));
    assertThat(outcome(result(applicant.application()))).isEqualTo("PASSED");
  }
}
