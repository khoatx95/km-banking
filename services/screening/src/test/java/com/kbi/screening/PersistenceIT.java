package com.kbi.screening;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.kbi.screening.application.model.Delivery;
import com.kbi.screening.application.port.in.CommandUseCase;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** What is stored, and what stays true when two screenings run at once. */
class PersistenceIT extends Stack {
  @Autowired CommandUseCase commands;

  @AfterEach
  void repair() {
    others().reset();
  }

  private void screenNow(UUID application, UUID command) {
    commands.screen(new Delivery(UUID.randomUUID(), application, nextSequence()), command);
  }

  @Test
  @Tag("CON-001")
  @Tag("CON-003")
  @Tag("CON-007")
  void applicationsWithOneNumberScreenedTogetherSeeEachOther() {
    for (int round = 0; round < 5; round++) {
      Applicant first = applicant();
      Applicant second = applicant("NGUYEN VAN A", first.number());

      CompletableFuture.allOf(
              CompletableFuture.runAsync(() -> screenNow(first.application(), UUID.randomUUID())),
              CompletableFuture.runAsync(() -> screenNow(second.application(), UUID.randomUUID())))
          .join();

      // Whichever was second saw the first: the number never passes twice.
      assertThat(
              owner()
                  .sql("select outcome from screening_check where application_id in (:ids)")
                  .param("ids", List.of(first.application(), second.application()))
                  .query(String.class)
                  .list())
          .containsExactlyInAnyOrder("CLEAR", "HIT");
    }
  }

  @Test
  @Tag("CON-002")
  void oneCommandHandledTwiceAtOnceLeavesOneCheck() {
    Applicant applicant = applicant();
    UUID command = UUID.randomUUID();
    others().delayed.put("watchlist", 300L);

    var one = CompletableFuture.runAsync(() -> screenNow(applicant.application(), command));
    var two = CompletableFuture.runAsync(() -> screenNow(applicant.application(), command));
    // The one that loses the insert fails and is delivered again.
    var unused = catchThrowable(() -> CompletableFuture.allOf(one, two).join());

    assertThat(rows("screening_check", applicant.application())).isEqualTo(1);
  }

  @Test
  @Tag("DB-001")
  @Tag("DB-008")
  @Tag("DB-012")
  void theStoredRecordsBelongTogetherAndSayWhen() {
    others().records = "{\"customerReference\":\"C-1\"}";
    Applicant applicant = applicant();

    screen(applicant.application());

    var stored =
        owner()
            .sql(
                "select c.outcome || ' ' || c.policy_version || ' ' || m.match_source || ' ' ||"
                    + " m.list_name || ' ' || c.created_by from screening_check c join"
                    + " possible_match m on m.screening_id = c.screening_id where c.application_id"
                    + " = :id and c.created_at is not null and m.created_at is not null")
            .param("id", applicant.application())
            .query(String.class)
            .single();
    assertThat(stored).isEqualTo("HIT 2026-12-1 EXISTING_CUSTOMER core-banking screening");
    assertThat(
            owner()
                .sql("select approver from policy_version where policy_version = '2026-12-1'")
                .query(String.class)
                .single())
        .contains("DEC-028");
  }
}
