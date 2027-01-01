package com.kbi.provisioning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The API as an operator uses it. */
class ApiIT extends Stack {
  private static final String REPLAYS = "/v1/dead-letter-replays";

  private static String opening(String application) {
    return "/v1/applications/" + application + "/account-opening";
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
  void theReplayIsAcceptedAsTheContractSays() {
    var replayed = api().post(REPLAYS, operator(), "");

    assertThat(replayed.status()).isEqualTo(202);
    assertThat(replayed.body()).isEmpty();
  }

  @Test
  @Tag("API-001")
  @Tag("CONTRACT-001")
  @Tag("CONTRACT-002")
  @Tag("CONTRACT-003")
  void theStateOfAnAccountOpeningIsReadAsTheContractSays() {
    Applicant applicant = approved();
    provision(applicant);
    await().until(() -> "COMPLETED".equals(state(applicant.application())));

    var read = api().get(opening(applicant.application().toString()), operator());

    assertThat(read.status()).as(read.body()).isEqualTo(200);
    conforms("AccountOpening", read);
    assertThat(read.body())
        .contains("\"state\":\"COMPLETED\"")
        .contains("\"lastOutcome\":\"account-created\"")
        .doesNotContain(applicant.identityNumber());
  }

  @Test
  @Tag("API-003")
  @Tag("ERR-001")
  @Tag("CONTRACT-007")
  void anApplicationWithoutAccountOpeningIsNotFound() {
    var unknown = api().get(opening(UUID.randomUUID().toString()), operator());

    assertThat(unknown.status()).isEqualTo(404);
    assertThat(unknown.header("Content-Type")).startsWith("application/problem+json");
    conforms("Problem", unknown);
    assertThat(unknown.body()).contains("\"reason\":\"UNKNOWN\"");
  }

  @Test
  @Tag("API-002")
  @Tag("ERR-002")
  @Tag("INPUT-01")
  @Tag("INPUT-03")
  void requestsThatBreakTheContractAreRefusedAsProblems() {
    var badId = api().get(opening("not-a-uuid"), operator());

    assertThat(badId.status()).as(badId.body()).isEqualTo(400);
    assertThat(badId.header("Content-Type")).startsWith("application/problem+json");
    conforms("Problem", badId);
    assertThat(badId.body()).doesNotContain("Exception").doesNotContain("com.kbi");
    // The firewall of the framework refuses the empty segment before the caller is known.
    var noId = api().get(opening(""), operator());
    assertThat(noId.status()).isIn(400, 401, 404);
  }

  @Test
  @Tag("INPUT-12")
  void theReplayTakesNoBody() {
    var refused = api().post(REPLAYS, operator(), "{\"broken");

    assertThat(refused.status()).as(refused.body()).isEqualTo(400);
    assertThat(refused.header("Content-Type")).startsWith("application/problem+json");
  }

  @Test
  @Tag("API-010")
  void theReplayNeedsItsAuthorizationHeader() {
    var refused = api().send("POST", REPLAYS, null, "", "application/json");

    assertThat(refused.status()).isEqualTo(401);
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
    var sql = api().get("/v1/'%3B%20drop%20table%20provisioning_request%3B%20--", operator());
    var traversal = api().get("/v1/..%2F..%2Factuator%2Fenv", operator());

    // The firewall of the framework refuses some paths before the caller is known.
    assertThat(sql.status()).isIn(400, 401, 403, 404);
    assertThat(traversal.status()).isIn(400, 401, 403, 404);
    assertThat(owner().sql("select count(*) from provisioning_request").query(Long.class).single())
        .isNotNull();
  }
}
