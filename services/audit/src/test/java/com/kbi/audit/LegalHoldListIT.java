package com.kbi.audit;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The list of requests for legal holds by status (PRD-004 FR-022). */
class LegalHoldListIT extends Stack {
  private static final String LIST = "/v1/legal-holds?status=";

  private String requested(UUID application) {
    var answer =
        api()
            .post(
                "/v1/legal-holds",
                compliance("c-list"),
                "{\"applicationId\":\""
                    + application
                    + "\",\"change\":\"PLACE\",\"reasonCode\":\"DISPUTE\","
                    + "\"caseReference\":\"CASE-2026-7\"}");
    assertThat(answer.status()).as(answer.body()).isEqualTo(201);
    return answer.json().get("requestId").asString();
  }

  private List<String> ids(String status, int limit) {
    List<String> found = new ArrayList<>();
    String cursor = "";
    while (cursor != null) {
      var page = api().get(LIST + status + "&limit=" + limit + cursor, auditor());
      assertThat(page.status()).as(page.body()).isEqualTo(200);
      assertThat(Contracts.problems("openapi.yaml", "HoldList", page.json())).isEmpty();
      page.json().get("items").forEach(item -> found.add(item.get("requestId").asString()));
      var next = page.json().get("nextCursor");
      cursor = next == null || next.isNull() ? null : "&cursor=" + next.asString();
    }
    return found;
  }

  @Test
  @Tag("API-008")
  @Tag("API-009")
  @Tag("CONTRACT-001")
  void theRequestsAreListedByStatusInPagesTheOldestFirst() {
    String first = requested(UUID.randomUUID());
    String second = requested(UUID.randomUUID());
    String confirmed = requested(UUID.randomUUID());
    var confirmation =
        api().post("/v1/legal-holds/" + confirmed + "/confirmations", compliance("c-two"), "");
    assertThat(confirmation.status()).isEqualTo(200);

    var waiting = ids("PENDING_CONFIRMATION", 1);

    assertThat(waiting).containsSubsequence(first, second).doesNotHaveDuplicates();
    assertThat(waiting).doesNotContain(confirmed);
    assertThat(ids("PENDING_SERVICES", 100)).contains(confirmed).doesNotContain(first);
    assertThat(ids("IN_EFFECT", 100)).doesNotContain(first, second, confirmed);
  }

  @Test
  @Tag("AUTHZ-002")
  @Tag("INPUT-01")
  void onlyAuditorsAndCompliancePeopleAsk() {
    String path = LIST + "PENDING_CONFIRMATION";

    assertThat(api().get(path, compliance("c-list")).status()).isEqualTo(200);
    assertThat(api().get(path, Settings.ISSUER.token("operator-1", "operator")).status())
        .isEqualTo(403);
    assertThat(api().get(path, null).status()).isEqualTo(401);
    assertThat(api().get("/v1/legal-holds", auditor()).status()).isEqualTo(400);
    assertThat(api().get(LIST + "SOMETHING", auditor()).status()).isEqualTo(400);
    assertThat(api().get(path + "&limit=101", auditor()).status()).isEqualTo(400);
    assertThat(api().get(path + "&cursor=1", auditor()).status()).isEqualTo(400);
  }

  @Test
  @Tag("API-007")
  void theServerAnswersWhatItCannotReadWithTheSameProblem() {
    var answer = api().get(LIST + "x".repeat(9000), auditor());

    assertThat(answer.status()).isEqualTo(414);
    assertThat(answer.header("Content-Type")).startsWith("application/problem+json");
    assertThat(answer.json().get("status").asInt()).isEqualTo(414);
  }
}
