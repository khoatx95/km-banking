package com.kbi.notification;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The API as the app and an operator use it. */
class ApiIT extends Stack {
  private static final String REPLAYS = "/v1/dead-letter-replays";

  private static String target(UUID application) {
    return "/v1/applications/" + application + "/push-target";
  }

  private static String receipt(Object application, Object message) {
    return "/v1/applications/" + application + "/messages/" + message + "/receipt";
  }

  private Api.Answer put(UUID application, String body) {
    return api().send("PUT", target(application), step(application), body, "application/json");
  }

  private static void isProblem(Api.Answer answer, int status) {
    assertThat(answer.status()).as(answer.body()).isEqualTo(status);
    assertThat(answer.header("Content-Type")).startsWith("application/problem+json");
    assertThat(Contracts.problems("openapi.yaml", "Problem", answer.json())).isEmpty();
    assertThat(answer.body()).doesNotContain("Exception").doesNotContain("com.kbi");
  }

  @Test
  @Tag("API-001")
  @Tag("API-007")
  @Tag("CONTRACT-001")
  @Tag("CONTRACT-002")
  @Tag("CONTRACT-004")
  void theCallsOfTheAppAndTheOperatorAreAcceptedAsTheContractSays() {
    Applicant applicant = applicant();
    var stored = put(applicant.application(), "{\"deviceToken\":\"abc:DEF_1-2\"}");
    changes(applicant.application(), "SIGNING_PENDING");

    var confirmed =
        api()
            .post(
                receipt(applicant.application(), message(applicant.application())),
                step(applicant.application()),
                "");
    var replayed = api().post(REPLAYS, operator(), "");

    assertThat(stored.status()).isEqualTo(204);
    assertThat(confirmed.status()).as(confirmed.body()).isEqualTo(204);
    assertThat(confirmed.body()).isEmpty();
    assertThat(replayed.status()).isEqualTo(202);
  }

  @Test
  @Tag("API-003")
  @Tag("ERR-001")
  @Tag("CONTRACT-007")
  void messageOfAnotherApplicationIsNotFound() {
    Applicant mine = applicant();
    Applicant other = applicant();
    changes(other.application(), "SIGNING_PENDING");

    var unknown =
        api()
            .post(
                receipt(mine.application(), message(other.application())),
                step(mine.application()),
                "");
    var foreign =
        api()
            .post(
                receipt(other.application(), message(other.application())),
                step(mine.application()),
                "");

    isProblem(unknown, 404);
    isProblem(foreign, 404);
    assertThat(unknown.body()).contains("\"reason\":\"UNKNOWN\"");
  }

  @Test
  @Tag("API-002")
  @Tag("API-010")
  @Tag("CONTRACT-003")
  @Tag("ERR-002")
  @Tag("INPUT-01")
  @Tag("INPUT-03")
  @Tag("INPUT-05")
  @Tag("INPUT-12")
  void requestsThatBreakTheContractAreRefusedAsProblems() {
    UUID application = UUID.randomUUID();

    isProblem(put(application, "{}"), 400);
    isProblem(put(application, "{\"deviceToken\":\"with space\"}"), 400);
    isProblem(put(application, "{\"deviceToken\":\"a\",\"applicationId\":\"b\"}"), 400);
    isProblem(put(application, "{\"deviceToken\":"), 400);
    isProblem(api().post(receipt(application, "not-a-uuid"), step(application), ""), 400);
    var wrongType = api().send("PUT", target(application), step(application), "a", "text/plain");
    isProblem(wrongType, 415);
    assertThat(rows("push_target", application)).isZero();
  }

  @Test
  @Tag("API-006")
  @Tag("INPUT-02")
  void bodiesOfTheWrongSizeAreRefused() {
    var large = put(UUID.randomUUID(), "1".repeat(1_100_000));

    assertThat(large.status()).isEqualTo(413);
  }

  @Test
  @Tag("INPUT-06")
  @Tag("INPUT-09")
  void injectionAndTraversalChangeNothing() {
    UUID application = UUID.randomUUID();
    var sql =
        api()
            .post(
                receipt(application, "'%3B%20drop%20table%20message%3B%20--"),
                step(application),
                "");
    var traversal = api().post("/v1/applications/..%2F..%2Factuator/push-target", null, "");
    var stored = put(application, "{\"deviceToken\":\"a';drop table push_target;--\"}");

    // The firewall of the framework refuses some paths before the caller is known.
    assertThat(sql.status()).isIn(400, 401, 404);
    assertThat(traversal.status()).isIn(400, 401, 403, 404);
    assertThat(stored.status()).isEqualTo(400);
    assertThat(owner().sql("select count(*) from message").query(Long.class).single()).isNotNull();
  }
}
