package com.kbi.screening;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The blocklist is in force only when two people have handled it (SAD-001 Versioned policies). */
class BlocklistIT extends Stack {
  private List<String> actors(UUID importId) {
    return owner()
        .sql(
            "select payload from outbox_event where topic = 'screening.audit-recorded.v1' and"
                + " payload like :like order by created_at, sequence_number")
        .param("like", "%" + importId + "%")
        .query(String.class)
        .list()
        .stream()
        .map(event -> Events.JSON.readTree(event).get("data"))
        .map(data -> data.get("actor").asString() + " " + data.get("action").asString())
        .toList();
  }

  private boolean approved(UUID importId) {
    return owner()
        .sql("select approved_by is not null from blocklist_import where import_id = :id")
        .param("id", importId)
        .query(Boolean.class)
        .single();
  }

  @Test
  @Tag("FLOW-002")
  @Tag("TX-008")
  void theProposerCannotApproveAndNothingChanges() {
    String number = newNumber();
    UUID importId = proposed("alice", number);

    var own = approve(compliance("alice"), importId, number);

    assertThat(own.status()).isEqualTo(403);
    assertThat(own.json().get("reason").asString()).isEqualTo("SAME_PERSON");
    assertThat(approved(importId)).isFalse();
    assertThat(actors(importId)).containsExactly("alice blocklist-proposed");
  }

  @Test
  @Tag("FLOW-002")
  @Tag("IDEM-001")
  @Tag("IDEM-005")
  void importIsApprovedOnce() {
    String number = newNumber();
    UUID importId = proposed("alice", number);

    var first = approve(compliance("bob"), importId, number);
    var again = approve(compliance("carol"), importId, number);

    assertThat(first.status()).isEqualTo(200);
    assertThat(first.json().get("approved").asBoolean()).isTrue();
    assertThat(Contracts.problems("openapi.yaml", "Import", first.json())).isEmpty();
    assertThat(again.status()).isEqualTo(409);
    assertThat(actors(importId))
        .containsExactly("alice blocklist-proposed", "bob blocklist-approved");
  }

  @Test
  @Tag("CON-005")
  @Tag("API-004")
  void approvalsAtTheSameTimeTakeEffectOnce() {
    String number = newNumber();
    UUID importId = proposed("alice", number);

    var one =
        CompletableFuture.supplyAsync(() -> approve(compliance("bob"), importId, number).status());
    var two =
        CompletableFuture.supplyAsync(
            () -> approve(compliance("carol"), importId, number).status());

    assertThat(List.of(one.join(), two.join())).containsExactlyInAnyOrder(200, 409);
    assertThat(actors(importId)).hasSize(2);
  }

  @Test
  @Tag("IDEM-001")
  void proposalSentAgainIsTheSameImportAndAnotherContentIsRefused() {
    UUID importId = UUID.randomUUID();
    String number = newNumber();
    var first = put(compliance("alice"), importId, number);

    var again = put(compliance("alice"), importId, number);
    var other = put(compliance("alice"), importId, newNumber());
    var more = put(compliance("alice"), importId, number, newNumber());
    var stranger = put(compliance("bob"), importId, number);

    assertThat(again.status()).isEqualTo(200);
    assertThat(again.body()).isEqualTo(first.body());
    for (Api.Answer answer : List.of(other, more, stranger)) {
      assertThat(answer.status()).isEqualTo(409);
      assertThat(answer.json().get("reason").asString()).isEqualTo("OTHER_CONTENT");
    }
    assertThat(actors(importId)).containsExactly("alice blocklist-proposed");
  }

  @Test
  void anOlderProposalCannotReplaceTheListInForce() {
    String first = newNumber();
    String second = newNumber();
    UUID older = proposed("alice", first);
    UUID newer = proposed("alice", second);
    assertThat(approve(compliance("bob"), newer, second).status()).isEqualTo(200);

    var late = approve(compliance("bob"), older, first);

    assertThat(late.status()).isEqualTo(409);
    assertThat(approved(older)).isFalse();
  }

  @Test
  void anEmptyListAndRepeatedNumbersAreAccepted() {
    String number = newNumber();

    UUID empty = proposed("alice");
    UUID repeated = proposed("alice", number, number);

    assertThat(approve(compliance("bob"), empty).status()).isEqualTo(200);
    assertThat(
            owner()
                .sql("select count(*) from blocklist_entry where import_id = :id")
                .param("id", repeated)
                .query(Long.class)
                .single())
        .isEqualTo(1);
  }

  @Test
  @Tag("DB-012")
  @Tag("AUDIT-04")
  @Tag("DATA-01")
  void theStoreSaysWhoChangedTheListAndHoldsNoNumberInClear() {
    String number = newNumber();
    UUID importId = proposed("alice", number);
    approve(compliance("bob"), importId, number);

    assertThat(
            owner()
                .sql(
                    "select created_by || ' ' || updated_by from blocklist_import where import_id ="
                        + " :id and updated_at > created_at")
                .param("id", importId)
                .query(String.class)
                .single())
        .isEqualTo("alice bob");
    assertThat(
            owner()
                .sql(
                    "select coalesce(string_agg(t::text, ' '), '') from (select number_hash from"
                        + " blocklist_entry union all select number_hash from identity_hash union"
                        + " all select payload from outbox_event) t")
                .query(String.class)
                .single())
        .doesNotContain(number);
  }
}
