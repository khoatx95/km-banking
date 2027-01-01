package com.kbi.onboarding;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The list of the applications that wait for an operator (PRD-004 FR-018). */
class RecoveryIT extends Stack {
  private static final String LIST = "/v1/applications?status=MANUAL_RECOVERY";

  private UUID stuck() {
    UUID application = provisioning();
    // No answer within the limit of the step.
    timePasses(application);
    return application;
  }

  private List<String> all(int limit) {
    List<String> found = new ArrayList<>();
    String cursor = "";
    while (cursor != null) {
      var page = api().get(LIST + "&limit=" + limit + cursor, operator());
      assertThat(page.status()).as(page.body()).isEqualTo(200);
      page.json().get("items").forEach(item -> found.add(item.get("applicationId").asString()));
      var next = page.json().get("nextCursor");
      cursor = next == null || next.isNull() ? null : "&cursor=" + next.asString();
    }
    return found;
  }

  @Test
  @Tag("API-008")
  @Tag("API-009")
  void theWaitingApplicationsAreGivenInPagesWithoutCustomerData() {
    UUID first = stuck();
    UUID second = stuck();

    var found = all(1);
    var page = api().get(LIST + "&limit=100", operator());

    assertThat(found).containsSubsequence(first.toString(), second.toString());
    assertThat(found).doesNotHaveDuplicates();
    var item = page.json().get("items").get(0);
    assertThat(item.propertyNames())
        .isSubsetOf("applicationId", "since", "reasonCode")
        .contains("applicationId", "since");
  }

  @Test
  @Tag("AUTHZ-002")
  @Tag("AUTHZ-01")
  @Tag("INPUT-01")
  void onlyOperatorsAskAndOnlyForTheRecoveryStatus() {
    assertThat(api().get(LIST, bff()).status()).isEqualTo(403);
    assertThat(api().get(LIST, null).status()).isEqualTo(401);
    assertThat(api().get("/v1/applications?status=DRAFT", operator()).status()).isEqualTo(400);
    assertThat(api().get("/v1/applications", operator()).status()).isEqualTo(400);
    assertThat(api().get(LIST + "&limit=101", operator()).status()).isEqualTo(400);
    assertThat(api().get(LIST + "&cursor=1", operator()).status()).isEqualTo(400);
  }

  @Test
  @Tag("API-007")
  void theServerAnswersWhatItCannotReadWithTheSameProblem() {
    var answer = api().get(LIST + "&cursor=" + "1".repeat(9000), operator());

    assertThat(answer.status()).isEqualTo(414);
    assertThat(answer.header("Content-Type")).startsWith("application/problem+json");
    assertThat(answer.json().get("status").asInt()).isEqualTo(414);
  }
}
