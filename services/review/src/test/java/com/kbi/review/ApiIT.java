package com.kbi.review;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The API as the review console uses it. */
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
  void theQueueAndTheStepsFollowTheContract() {
    String caseId = open(applicant());

    var claimed = claim(caseId, rita());
    var queue = api().get("/v1/cases", rita());

    assertThat(claimed.status()).isEqualTo(200);
    conforms("Case", claimed);
    assertThat(queue.status()).isEqualTo(200);
    conforms("Queue", queue);
    conforms("Case", propose(caseId, rita(), "APPROVE", "identity-confirmed"));
  }

  @Test
  @Tag("API-002")
  @Tag("API-010")
  @Tag("CONTRACT-003")
  @Tag("CONTRACT-007")
  @Tag("ERR-002")
  @Tag("INPUT-01")
  @Tag("INPUT-03")
  @Tag("INPUT-04")
  @Tag("INPUT-05")
  @Tag("ABUSE-03")
  void requestsThatBreakTheContractAreRefusedAsProblems() {
    for (var refused :
        java.util.List.of(
            api().get("/v1/cases/not-a-uuid", rita()),
            api().get("/v1/cases?limit=101", rita()),
            api().get("/v1/cases?cursor=nowhere", rita()),
            api().post("/v1/cases/" + UUID.randomUUID() + "/proposal", rita(), "{}"),
            api().post("/v1/cases/" + UUID.randomUUID() + "/confirmation", rita(), "[]"))) {
      assertThat(refused.status()).as(refused.body()).isEqualTo(400);
      assertThat(refused.header("Content-Type")).startsWith("application/problem+json");
      conforms("Problem", refused);
      assertThat(refused.body()).doesNotContain("Exception").doesNotContain("com.kbi");
    }
  }

  @Test
  @Tag("API-003")
  @Tag("ERR-001")
  void whatDoesNotExistIsNotFound() {
    var missing = api().get("/v1/cases/" + UUID.randomUUID(), rita());

    assertThat(missing.status()).isEqualTo(404);
    assertThat(missing.json().get("reason").asString()).isEqualTo("UNKNOWN");
    assertThat(claim(UUID.randomUUID().toString(), rita()).status()).isEqualTo(404);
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
    var sql = api().get("/v1/cases/'%3B%20drop%20table%20review_case%3B%20--", rita());
    var traversal = api().get("/v1/cases/..%2F..%2Factuator%2Fenv", rita());

    // The firewall of the framework refuses some paths before the caller is known.
    assertThat(sql.status()).isIn(400, 401, 404);
    assertThat(traversal.status()).isIn(400, 401, 404);
    assertThat(owner().sql("select count(*) from review_case").query(Long.class).single())
        .isNotNull();
  }
}
