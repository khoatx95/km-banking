package com.kbi.risk;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.kbi.risk.application.model.Delivery;
import com.kbi.risk.application.port.in.CommandUseCase;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** What is stored, and what stays true when two decisions are made at once. */
class PersistenceIT extends Stack {
  @Autowired CommandUseCase commands;

  @AfterEach
  void repair() {
    others().reset();
  }

  private void decideNow(Applicant applicant, UUID command) {
    commands.decide(
        new Delivery(UUID.randomUUID(), applicant.application(), nextSequence()),
        command,
        applicant.ekycCheck(),
        applicant.screeningCheck());
  }

  @Test
  @Tag("CON-005")
  void auditNumbersOfDecisionsMadeTogetherAreGivenOneAfterAnother() {
    var running =
        Stream.generate(Stack::applicant)
            .limit(6)
            .map(applicant ->
                CompletableFuture.runAsync(() -> decideNow(applicant, UUID.randomUUID())))
            .toList();

    running.forEach(CompletableFuture::join);

    var numbers =
        owner()
            .sql("select sequence_number from outbox_event where topic = 'risk.audit-recorded.v1'")
            .query(Long.class)
            .list();
    assertThat(numbers).doesNotHaveDuplicates();
  }

  @Test
  @Tag("CON-001")
  @Tag("CON-002")
  @Tag("CON-003")
  @Tag("CON-007")
  void oneCommandHandledTwiceAtOnceLeavesOneDecision() {
    for (int round = 0; round < 5; round++) {
      Applicant applicant = applicant();
      UUID command = UUID.randomUUID();
      others().delayed.put(applicant.ekycCheck().toString(), 300L);

      var one = CompletableFuture.runAsync(() -> decideNow(applicant, command));
      var two = CompletableFuture.runAsync(() -> decideNow(applicant, command));
      // The one that loses the insert fails and is delivered again.
      var unused = catchThrowable(() -> CompletableFuture.allOf(one, two).join());

      assertThat(rows("risk_decision", applicant.application())).isEqualTo(1);
      assertThat(events(applicant.application(), DECIDED)).hasSize(1);
    }
  }

  @Test
  @Tag("DB-001")
  @Tag("DB-008")
  @Tag("DB-012")
  void theStoredRecordsBelongTogetherAndSayWhen() {
    Applicant applicant = applicant(Others.Ekyc.passed(), "MISMATCH");

    decide(applicant);

    var stored =
        owner()
            .sql(
                "select d.outcome || ' ' || d.policy_version || ' ' || i.sim_owner || ' ' ||"
                    + " d.created_by from risk_decision d join decision_input i on i.decision_id ="
                    + " d.decision_id where d.application_id = :id and d.created_at is not null and"
                    + " i.created_at is not null")
            .param("id", applicant.application())
            .query(String.class)
            .single();
    assertThat(stored).isEqualTo("REVIEW 2026-12-1 MISMATCH risk");
    assertThat(
            owner()
                .sql("select approver from policy_version where policy_version = '2026-12-1'")
                .query(String.class)
                .single())
        .contains("DEC-031");
  }
}
