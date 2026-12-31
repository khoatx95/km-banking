package com.kbi.screening;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** What waits for a second person, and the check of that person's copy (PRD-004 FR-024, FR-026). */
class BlocklistWaitingIT extends Stack {
  private static final String WAITING = "/v1/blocklist-imports?status=PENDING";

  /** Every waiting import, read page by page. */
  private Map<UUID, JsonNode> waiting(int limit) {
    Map<UUID, JsonNode> found = new HashMap<>();
    String cursor = "";
    while (cursor != null) {
      var page = api().get(WAITING + "&limit=" + limit + cursor, compliance("bob"));
      assertThat(page.status()).as(page.body()).isEqualTo(200);
      assertThat(Contracts.problems("openapi.yaml", "PendingImports", page.json())).isEmpty();
      for (JsonNode item : page.json().get("items")) {
        var again = found.put(UUID.fromString(item.get("importId").asString()), item);
        assertThat(again).as("an import on two pages").isNull();
      }
      var next = page.json().get("nextCursor");
      cursor = next == null || next.isNull() ? null : "&cursor=" + next.asString();
    }
    return found;
  }

  @Test
  @Tag("API-008")
  @Tag("API-009")
  @Tag("CONTRACT-001")
  @Tag("DATA-01")
  void theWaitingListCountsAgainstTheListInForce() {
    String kept = newNumber();
    String removed = newNumber();
    String added = newNumber();
    UUID inForce = proposed("alice", kept, removed);
    assertThat(approve(compliance("bob"), inForce, kept, removed).status()).isEqualTo(200);

    UUID first = proposed("alice", kept, added, newNumber());
    UUID second = proposed("carol");
    var found = waiting(1);

    assertThat(found).containsKeys(first, second).doesNotContainKey(inForce);
    JsonNode item = found.get(first);
    assertThat(item.get("entries").asLong()).isEqualTo(3);
    assertThat(item.get("additions").asLong()).isEqualTo(2);
    assertThat(item.get("removals").asLong()).isEqualTo(1);
    assertThat(item.get("proposedBy").asString()).isEqualTo("alice");
    assertThat(found.get(second).get("removals").asLong()).isEqualTo(2);
    assertThat(api().get(WAITING, compliance("bob")).body()).doesNotContain(kept, added, removed);
  }

  @Test
  void anImportOlderThanTheListInForceDoesNotWait() {
    String number = newNumber();
    UUID older = proposed("alice", newNumber());
    UUID newer = proposed("alice", number);
    assertThat(approve(compliance("bob"), newer, number).status()).isEqualTo(200);

    assertThat(waiting(100)).doesNotContainKeys(older, newer);
  }

  @Test
  @Tag("FLOW-002")
  @Tag("TX-008")
  @Tag("INPUT-05")
  void anotherCopyChangesNothingAndTheRightOneInAnyOrderStillApproves() {
    String one = newNumber();
    String two = newNumber();
    UUID importId = proposed("alice", one, two);

    var other = approve(compliance("bob"), importId, one, newNumber());
    var less = approve(compliance("bob"), importId, one);
    var more = approve(compliance("bob"), importId, one, two, newNumber());

    for (Api.Answer answer : new Api.Answer[] {other, less, more}) {
      assertThat(answer.status()).isEqualTo(409);
      assertThat(answer.json().get("reason").asString()).isEqualTo("COPY_DIFFERS");
      assertThat(answer.body()).doesNotContain(one, two);
    }
    assertThat(waiting(100)).containsKey(importId);

    assertThat(approve(compliance("bob"), importId, two, one, two).status()).isEqualTo(200);
    assertThat(waiting(100)).doesNotContainKey(importId);
  }

  @Test
  @Tag("AUTHZ-002")
  @Tag("INPUT-01")
  void onlyCompliancePeopleSeeWhatWaits() {
    assertThat(api().get(WAITING, operator()).status()).isEqualTo(403);
    assertThat(api().get(WAITING, null).status()).isEqualTo(401);
    for (String wrong :
        new String[] {
          "/v1/blocklist-imports",
          "/v1/blocklist-imports?status=APPROVED",
          WAITING + "&limit=101",
          WAITING + "&cursor=x"
        }) {
      assertThat(api().get(wrong, compliance("bob")).status()).as(wrong).isEqualTo(400);
    }
    var withoutCopy =
        api()
            .post(
                "/v1/blocklist-imports/" + UUID.randomUUID() + "/approval", compliance("bob"), "");
    assertThat(withoutCopy.status()).isIn(400, 415);
  }

  @Test
  @Tag("API-007")
  void theServerAnswersWhatItCannotReadWithTheSameProblem() {
    var answer = api().get(WAITING + "&cursor=" + "x".repeat(9000), compliance("bob"));

    assertThat(answer.status()).isEqualTo(414);
    assertThat(answer.header("Content-Type")).startsWith("application/problem+json");
    assertThat(answer.json().get("status").asInt()).isEqualTo(414);
  }
}
