package com.kbi.ekyc;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The API as risk and review use it. */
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
  void theDetailsOfCheckFollowTheContract() {
    Applicant applicant = applicant();
    String checkId = check(applicant.application()).get("checkId").asString();

    var answer = api().get("/v1/checks/" + checkId, risk());

    assertThat(answer.status()).isEqualTo(200);
    conforms("Check", answer);
    assertThat(answer.json().get("applicationId").asString())
        .isEqualTo(applicant.application().toString());
    assertThat(answer.json().get("outcome").asString()).isEqualTo("PASSED");
    assertThat(answer.body()).doesNotContain("NGUYEN").doesNotContain("001090000001");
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
    var refused = api().get("/v1/checks/not-a-uuid", risk());

    assertThat(refused.status()).as(refused.body()).isEqualTo(400);
    assertThat(refused.header("Content-Type")).startsWith("application/problem+json");
    conforms("Problem", refused);
    assertThat(refused.body()).doesNotContain("Exception").doesNotContain("com.kbi");
  }

  @Test
  @Tag("API-003")
  @Tag("ERR-001")
  void whatDoesNotExistIsNotFound() {
    var check = api().get("/v1/checks/" + UUID.randomUUID(), risk());

    assertThat(check.status()).isEqualTo(404);
    assertThat(check.json().get("reason").asString()).isEqualTo("UNKNOWN");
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
    var sql = api().get("/v1/checks/'%3B%20drop%20table%20ekyc_check%3B%20--", risk());
    var traversal = api().get("/v1/checks/..%2F..%2Factuator%2Fenv", risk());

    // The firewall of the framework refuses some paths before the caller is known.
    assertThat(sql.status()).isIn(400, 401, 404);
    assertThat(traversal.status()).isIn(400, 401, 404);
    assertThat(owner().sql("select count(*) from ekyc_check").query(Long.class).single())
        .isNotNull();
  }
}
