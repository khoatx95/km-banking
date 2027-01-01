package com.kbi.ekyc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.kbi.ekyc.application.model.Delivery;
import com.kbi.ekyc.application.port.in.CommandUseCase;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** What is stored, and what stays true when two checks run at once. */
class PersistenceIT extends Stack {
  @Autowired CommandUseCase commands;

  @AfterEach
  void repair() {
    others().reset();
  }

  private void checkNow(UUID application, UUID command) {
    commands.check(
        new Delivery(UUID.randomUUID(), application, nextSequence()),
        command,
        Instant.parse("2026-12-29T03:00:00Z"));
  }

  @Test
  @Tag("CON-001")
  @Tag("CON-003")
  @Tag("CON-007")
  void capturesCheckedTogetherAreCountedOneByOne() {
    others().likeness = 0.2;
    for (int round = 0; round < 5; round++) {
      UUID application = applicant().application();

      var one = CompletableFuture.runAsync(() -> checkNow(application, UUID.randomUUID()));
      var two = CompletableFuture.runAsync(() -> checkNow(application, UUID.randomUUID()));
      // The one that takes the same number fails and is delivered again.
      var unused = catchThrowable(() -> CompletableFuture.allOf(one, two).join());

      assertThat(rows("capture_attempt", application))
          .isPositive()
          .isEqualTo(rows("ekyc_check", application));
      assertThat(
              owner()
                  .sql("select attempt_number from capture_attempt where application_id = :id")
                  .param("id", application)
                  .query(Integer.class)
                  .list())
          .doesNotHaveDuplicates();
    }
  }

  @Test
  @Tag("CON-005")
  void auditNumbersOfChecksMadeTogetherAreGivenOneAfterAnother() {
    var running =
        Stream.generate(() -> applicant().application())
            .limit(6)
            .map(application ->
                CompletableFuture.runAsync(() -> checkNow(application, UUID.randomUUID())))
            .toList();

    running.forEach(CompletableFuture::join);

    var numbers =
        owner()
            .sql("select sequence_number from outbox_event where topic = 'ekyc.audit-recorded.v1'")
            .query(Long.class)
            .list();
    assertThat(numbers).doesNotHaveDuplicates();
  }

  @Test
  @Tag("CON-002")
  void oneCommandHandledTwiceAtOnceLeavesOneCheck() {
    Applicant applicant = applicant();
    UUID command = UUID.randomUUID();
    others().delayed.put("chip-verifications", 300L);

    var one = CompletableFuture.runAsync(() -> checkNow(applicant.application(), command));
    var two = CompletableFuture.runAsync(() -> checkNow(applicant.application(), command));
    // The one that loses the insert fails and is delivered again.
    var unused = catchThrowable(() -> CompletableFuture.allOf(one, two).join());

    assertThat(rows("ekyc_check", applicant.application())).isEqualTo(1);
  }

  @Test
  @Tag("DB-001")
  @Tag("DB-008")
  @Tag("DB-012")
  void theStoredRecordsBelongTogetherAndSayWhen() {
    others().likeness = 0.2;
    Applicant applicant = applicant();

    check(applicant.application());

    var stored =
        owner()
            .sql(
                "select c.outcome || ' ' || c.policy_version || ' ' || a.attempt_number || ' ' ||"
                    + " c.created_by from ekyc_check c join capture_attempt a on a.check_id ="
                    + " c.check_id where c.application_id = :id and c.created_at is not null and"
                    + " a.created_at is not null")
            .param("id", applicant.application())
            .query(String.class)
            .single();
    assertThat(stored).isEqualTo("RECAPTURE 2026-12-1 1 ekyc");
    assertThat(
            owner()
                .sql("select approver from policy_version where policy_version = '2026-12-1'")
                .query(String.class)
                .single())
        .contains("DEC-030");
  }
}
