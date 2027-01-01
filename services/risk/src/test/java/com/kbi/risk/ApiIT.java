package com.kbi.risk;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The API as review uses it. */
class ApiIT extends Stack {
  private static final String REPLAYS = "/v1/dead-letter-replays";

  @AfterEach
  void repair() {
    others().reset();
  }

  private static void conforms(String schema, Api.Answer answer) {
    assertThat(Contracts.problems("openapi.yaml", schema, answer.json()))
        .as(answer.body())
        .isEmpty();
  }

  @Test
  @Tag("API-001")
  @Tag("API-007")
  @Tag("CONTRACT-001")
  @Tag("CONTRACT-002")
  @Tag("CONTRACT-004")
  void theDetailsOfDecisionFollowTheContract() {
    Applicant applicant = applicant(Others.Ekyc.passed(), "MATCH", "screening-watchlist");
    String decisionId = decide(applicant).get("decisionId").asString();

    var answer = api().get("/v1/decisions/" + decisionId, review());

    assertThat(answer.status()).isEqualTo(200);
    conforms("Decision", answer);
    assertThat(answer.json().get("applicationId").asString())
        .isEqualTo(applicant.application().toString());
    assertThat(answer.json().get("outcome").asString()).isEqualTo("REVIEW");
  }

  @Test
  @Tag("API-002")
  @Tag("API-010")
  @Tag("CONTRACT-003")
  @Tag("CONTRACT-007")
  @Tag("ERR-002")
  @Tag("INPUT-01")
  @Tag("INPUT-03")
  @Tag("INPUT-05")
  void requestsThatBreakTheContractAreRefusedAsProblems() {
    var refused = api().get("/v1/decisions/not-a-uuid", review());

    assertThat(refused.status()).as(refused.body()).isEqualTo(400);
    assertThat(refused.header("Content-Type")).startsWith("application/problem+json");
    conforms("Problem", refused);
    assertThat(refused.body()).doesNotContain("Exception").doesNotContain("com.kbi");
  }

  @Test
  @Tag("API-003")
  @Tag("ERR-001")
  void whatDoesNotExistIsNotFound() {
    var missing = api().get("/v1/decisions/" + UUID.randomUUID(), review());

    assertThat(missing.status()).isEqualTo(404);
    assertThat(missing.json().get("reason").asString()).isEqualTo("UNKNOWN");
  }

  @Test
  @Tag("API-006")
  @Tag("INPUT-02")
  void bodiesOfTheWrongSizeAreRefused() {
    var large = api().post(REPLAYS, operator(), "1".repeat(1_100_000));

    assertThat(large.status()).isEqualTo(413);
  }

  @Test
  @Tag("INPUT-06")
  @Tag("INPUT-09")
  @Tag("INPUT-12")
  void injectionAndTraversalChangeNothing() {
    var sql = api().get("/v1/decisions/'%3B%20drop%20table%20risk_decision%3B%20--", review());
    var traversal = api().get("/v1/decisions/..%2F..%2Factuator%2Fenv", review());

    // The firewall of the framework refuses some paths before the caller is known.
    assertThat(sql.status()).isIn(400, 401, 404);
    assertThat(traversal.status()).isIn(400, 401, 404);
    assertThat(owner().sql("select count(*) from risk_decision").query(Long.class).single())
        .isNotNull();
  }
}
