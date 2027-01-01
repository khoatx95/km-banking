package com.kbi.risk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.kbi.risk.application.model.Delivery;
import com.kbi.risk.application.port.in.CommandUseCase;
import com.kbi.risk.application.port.in.DecisionDetailsUseCase;
import com.kbi.risk.domain.RiskDecision;
import com.kbi.risk.domain.Rules;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

/** The decisions of PRD-001 FR-029 to FR-031 and FR-040, against the contracts of the others. */
class RiskIT extends Stack {
  @Autowired MeterRegistry metrics;
  @Autowired CommandUseCase commands;
  @Autowired DecisionDetailsUseCase decisions;

  @AfterEach
  void repair() {
    others().reset();
  }

  private double postponed() {
    var counter = metrics.find("kbi.risk.decisions.postponed").counter();
    return counter == null ? 0 : counter.count();
  }

  private static String outcome(JsonNode result) {
    return result.get("outcome").asString();
  }

  private JsonNode details(JsonNode result) {
    return api().get("/v1/decisions/" + result.get("decisionId").asString(), review()).json();
  }

  @Test
  @Tag("FLOW-001")
  @Tag("FLOW-003")
  @Tag("CONTRACT-005")
  void cleanApplicationIsApprovedByItsContract() {
    Applicant applicant = applicant();

    JsonNode result = decide(applicant);

    assertThat(outcome(result)).isEqualTo("APPROVE");
    assertThat(reasons(result)).isEmpty();
    assertThat(audited(applicant.application())).containsExactly("application-decided");
    var event = Events.JSON.readTree(events(applicant.application(), DECIDED).getFirst());
    assertThat(Contracts.problems("asyncapi.yaml", "RiskDecisionMade", event)).isEmpty();
  }

  @Test
  @Tag("FLOW-003")
  void detailsHoldTheInputsAndTheRuleVersionAndNoData() {
    Applicant applicant = applicant();

    JsonNode details = details(decide(applicant));

    JsonNode inputs = details.get("inputs");
    assertThat(inputs.get("ekyc").get("checkId").asString())
        .isEqualTo(applicant.ekycCheck().toString());
    assertThat(inputs.get("ekyc").get("scores").get("faceScore").asDouble()).isEqualTo(0.97);
    assertThat(inputs.get("screening").get("hit").asBoolean()).isFalse();
    assertThat(inputs.get("simOwner").asString()).isEqualTo("MATCH");
    assertThat(details.get("score").asInt()).isZero();
    assertThat(details.get("policyVersion").asString()).isEqualTo("2026-12-1");
  }

  @Test
  @Tag("FLOW-004")
  void screeningMatchAndAnotherNumberOwnerGoToReview() {
    JsonNode matched = decide(applicant(Others.Ekyc.passed(), "MATCH", "screening-watchlist"));
    JsonNode other = decide(applicant(Others.Ekyc.passed(), "MISMATCH"));
    JsonNode unanswered = decide(applicant(Others.Ekyc.passed(), "UNAVAILABLE"));

    assertThat(outcome(matched)).isEqualTo("REVIEW");
    assertThat(reasons(matched)).containsExactly("screening-match", "screening-watchlist");
    assertThat(reasons(other)).containsExactly("sim-owner-mismatch");
    assertThat(reasons(unanswered)).containsExactly("sim-owner-unavailable");
  }

  @Test
  void childrenAndForeignersAreRejectedWhateverElseIsTrue() {
    var child = new Others.Ekyc("PASSED", true, false, true, 0.97, 0.02, 0.98);
    var foreigner = new Others.Ekyc("PASSED", true, true, false, 0.97, 0.02, 0.98);

    JsonNode young = decide(applicant(child));
    JsonNode abroad = decide(applicant(foreigner, "MISMATCH", "screening-watchlist"));

    assertThat(outcome(young)).isEqualTo("REJECT");
    assertThat(reasons(young)).containsExactly("under-age");
    assertThat(outcome(abroad)).isEqualTo("REJECT");
    assertThat(reasons(abroad)).containsExactly("not-citizen");
  }

  @Test
  @Tag("FLOW-004")
  void missingInputNeverGivesAnApproval() {
    var inconclusive = new Others.Ekyc("INCONCLUSIVE", true, true, true, 0.7, 0.1, 0.98);
    var nothing = new Others.Ekyc("RECAPTURE", false, true, true, null, null, null);

    assertThat(reasons(decide(applicant(inconclusive)))).contains("ekyc-inconclusive");
    assertThat(reasons(decide(applicant(nothing))))
        .containsExactly("ekyc-inconclusive", "input-ekyc-missing");
    Applicant unnamed = applicant();
    publish(REQUESTED, request(unnamed.application(), UUID.randomUUID(), Map.of()));
    assertThat(outcome(result(unnamed.application()))).isEqualTo("REVIEW");
    assertThat(reasons(result(unnamed.application())))
        .containsExactly("input-ekyc-missing", "input-screening-missing");
    // Checks of another application, and checks nobody has, count as missing.
    Applicant one = applicant();
    Applicant other = applicant();
    var borrowed = new Applicant(one.application(), other.ekycCheck(), UUID.randomUUID());
    assertThat(reasons(decide(borrowed)))
        .containsExactly("input-ekyc-missing", "input-screening-missing");
    // An application that identity does not know.
    Applicant unknown = applicant();
    others().owners.remove(unknown.application().toString());
    assertThat(reasons(decide(unknown))).containsExactly("sim-owner-unavailable");
  }

  @Test
  void weakSignalsAddUpToReview() {
    JsonNode one = decide(applicant(Others.Ekyc.scores(0.85, 0.02, 0.98)));
    JsonNode two = decide(applicant(Others.Ekyc.scores(0.85, 0.2, 0.98)));

    assertThat(outcome(one)).isEqualTo("APPROVE");
    assertThat(details(one).get("score").asInt()).isEqualTo(20);
    assertThat(outcome(two)).isEqualTo("REVIEW");
    assertThat(reasons(two)).containsExactly("score-high");
  }

  @Test
  @Tag("IDEM-001")
  @Tag("IDEM-003")
  @Tag("FLOW-007")
  void commandSentAgainIsAnsweredWithTheStoredDecision() {
    Applicant applicant = applicant();
    UUID command = UUID.randomUUID();
    publish(REQUESTED, request(applicant, command));
    final int calls = others().received("/v1/checks/").size();
    String first = result(applicant.application()).get("decisionId").asString();

    publish(REQUESTED, request(applicant, command));

    assertThat(events(applicant.application(), DECIDED)).hasSize(2);
    assertThat(result(applicant.application()).get("decisionId").asString()).isEqualTo(first);
    assertThat(rows("risk_decision", applicant.application())).isEqualTo(1);
    assertThat(others().received("/v1/checks/")).hasSize(calls);
  }

  @Test
  @Tag("IDEM-005")
  void theSameCommandWithOtherChecksKeepsItsFirstDecision() {
    Applicant applicant = applicant();
    UUID command = UUID.randomUUID();
    publish(REQUESTED, request(applicant, command));
    var changed =
        new Applicant(
            applicant.application(),
            applicant.ekycCheck(),
            others().screening(applicant.application(), "screening-watchlist"));

    publish(REQUESTED, request(changed, command));

    assertThat(outcome(result(applicant.application()))).isEqualTo("APPROVE");
    assertThat(rows("risk_decision", applicant.application())).isEqualTo(1);
  }

  @Test
  @Tag("IDEM-006")
  @Tag("RESOURCE-003")
  void decisionThatCannotBeMadeIsNotGuessedAndIsMadeWhenAskedAgain() {
    Applicant applicant = applicant();
    UUID command = UUID.randomUUID();
    final double before = postponed();
    others().failing.put("phone-owner-check", 503);

    Events.publish(REQUESTED, request(applicant, command));
    await().atMost(Duration.ofSeconds(30)).until(() -> postponed() > before);

    assertThat(events(applicant.application(), DECIDED)).isEmpty();
    assertThat(rows("risk_decision", applicant.application())).isZero();
    others().reset();
    publish(REQUESTED, request(applicant, command));
    assertThat(outcome(result(applicant.application()))).isEqualTo("APPROVE");
  }

  /** PRD-001 AC-020: the stored inputs and rule values give every recorded outcome again. */
  @Test
  void everyOneOfThousandDecisionsIsRepeatedFromWhatWasStored() {
    var random = new Random(20);
    var applications = new ArrayList<UUID>();
    for (int count = 0; count < 1000; count++) {
      Applicant applicant = varied(random);
      commands.decide(
          new Delivery(UUID.randomUUID(), applicant.application(), nextSequence()),
          UUID.randomUUID(),
          random.nextInt(10) == 0 ? null : applicant.ekycCheck(),
          random.nextInt(10) == 0 ? null : applicant.screeningCheck());
      applications.add(applicant.application());
    }

    List<RiskDecision> recorded =
        applications.stream()
            .map(application ->
                owner()
                    .sql("select decision_id from risk_decision where application_id = :id")
                    .param("id", application)
                    .query(UUID.class)
                    .single())
            .map(decisions::decision)
            .toList();

    var repeated =
        recorded.stream()
            .map(decision -> rulesOf(decision.policyVersion()).decide(decision.facts()))
            .toList();
    assertThat(repeated).isEqualTo(recorded.stream().map(RiskDecision::verdict).toList());
    assertThat(recorded)
        .extracting(decision -> decision.verdict().outcome().name())
        .contains("APPROVE", "REVIEW", "REJECT");
  }

  private static Applicant varied(Random random) {
    var ekyc =
        new Others.Ekyc(
            random.nextInt(8) == 0 ? "INCONCLUSIVE" : "PASSED",
            true,
            random.nextInt(10) != 0,
            random.nextInt(10) != 0,
            score(random, 0.8, 0.2),
            score(random, 0.0, 0.3),
            score(random, 0.8, 0.2));
    String owner =
        List.of("MATCH", "MATCH", "MATCH", "MISMATCH", "UNAVAILABLE").get(random.nextInt(5));
    return random.nextInt(8) == 0
        ? applicant(ekyc, owner, "screening-watchlist")
        : applicant(ekyc, owner);
  }

  private static double score(Random random, double from, double width) {
    return from + Math.round(random.nextDouble() * width * 100) / 100.0;
  }

  private static Rules rulesOf(String version) {
    return owner()
        .sql(
            "select face_comfort, attack_comfort, text_comfort, face_points, attack_points,"
                + " text_points, review_score, reject_score from policy_version where"
                + " policy_version = :version")
        .param("version", version)
        .query((row, number) ->
            new Rules(
                row.getDouble("face_comfort"),
                row.getDouble("attack_comfort"),
                row.getDouble("text_comfort"),
                row.getInt("face_points"),
                row.getInt("attack_points"),
                row.getInt("text_points"),
                row.getInt("review_score"),
                row.getInt("reject_score")))
        .single();
  }
}
