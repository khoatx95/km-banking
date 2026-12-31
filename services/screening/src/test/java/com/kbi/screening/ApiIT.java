package com.kbi.screening;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The API as risk, review and compliance use it. */
class ApiIT extends Stack {
  private static final String IMPORTS = "/v1/blocklist-imports";

  private static String one() {
    return IMPORTS + "/" + UUID.randomUUID();
  }

  private Api.Answer raw(String body) {
    return api().send("PUT", one(), compliance("alice"), body, "application/json");
  }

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
    others().watchlist =
        "[{\"list\":\"sanctions\",\"listVersion\":\"7\",\"score\":0.9,\"topic\":\"sanction\"}]";
    Applicant applicant = applicant();
    String checkId = screen(applicant.application()).get("checkId").asString();

    var answer = api().get("/v1/checks/" + checkId, risk());

    assertThat(answer.status()).isEqualTo(200);
    conforms("Check", answer);
    assertThat(answer.json().get("applicationId").asString())
        .isEqualTo(applicant.application().toString());
    assertThat(answer.json().get("matches").get(0).get("list").asString()).isEqualTo("sanctions");
    assertThat(answer.body()).doesNotContain("NGUYEN").doesNotContain(applicant.number());
    var proposal = propose(compliance("alice"), newNumber());
    assertThat(proposal.status()).isEqualTo(200);
    conforms("Import", proposal);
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
    String compliance = compliance("alice");
    var refused =
        List.of(
            raw("{}"),
            propose(compliance, "12345"),
            raw("{\"identityNumbers\":[null]}"),
            raw("{\"identityNumbers\":[],\"approved\":true}"),
            api().post(IMPORTS + "/not-a-uuid/approval", compliance, ""),
            api().get("/v1/checks/not-a-uuid", risk()));

    for (Api.Answer answer : refused) {
      assertThat(answer.status()).as(answer.body()).isEqualTo(400);
      assertThat(answer.header("Content-Type")).startsWith("application/problem+json");
      conforms("Problem", answer);
      assertThat(answer.body()).doesNotContain("Exception").doesNotContain("com.kbi");
    }
  }

  @Test
  @Tag("API-003")
  @Tag("ERR-001")
  void whatDoesNotExistIsNotFound() {
    var check = api().get("/v1/checks/" + UUID.randomUUID(), risk());

    assertThat(check.status()).isEqualTo(404);
    assertThat(check.json().get("reason").asString()).isEqualTo("UNKNOWN");
    assertThat(approve(compliance("bob"), UUID.randomUUID()).status()).isEqualTo(404);
  }

  @Test
  @Tag("API-006")
  @Tag("INPUT-02")
  void bodiesOfTheWrongTypeOrSizeAreRefused() {
    var wrong =
        api()
            .send(
                "PUT",
                one(),
                compliance("alice"),
                "identityNumbers=001099000001",
                "application/x-www-form-urlencoded");
    var large = raw("1".repeat(1_100_000));
    var largeApproval =
        api()
            .post(
                IMPORTS + "/" + UUID.randomUUID() + "/approval",
                compliance("alice"),
                "1".repeat(1_100_000));

    assertThat(wrong.status()).isIn(400, 415);
    assertThat(large.status()).isEqualTo(413);
    assertThat(largeApproval.status()).isEqualTo(413);
  }

  @Test
  @Tag("INPUT-06")
  @Tag("INPUT-09")
  @Tag("INPUT-12")
  void injectionTraversalAndMalformedBodiesChangeNothing() {
    var sql = propose(compliance("alice"), "'; drop table blocklist_import; --");
    var traversal = api().get("/v1/checks/..%2F..%2Factuator%2Fenv", risk());
    var broken = raw("{\"identityNumbers\":");

    assertThat(sql.status()).isEqualTo(400);
    assertThat(traversal.status()).isIn(400, 401, 404);
    assertThat(broken.status()).isEqualTo(400);
    assertThat(owner().sql("select count(*) from blocklist_import").query(Long.class).single())
        .isNotNull();
  }
}
