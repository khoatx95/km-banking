package com.kbi.review;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.kbi.review.application.model.Delivery;
import com.kbi.review.application.port.in.CommandUseCase;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** What is stored, and what stays true when two things happen at once. */
class PersistenceIT extends Stack {
  @Autowired CommandUseCase commands;

  @AfterEach
  void repair() {
    others().reset();
  }

  private void openNow(Applicant applicant, UUID command) {
    commands.openCase(
        new Delivery(UUID.randomUUID(), applicant.application(), nextSequence()),
        command,
        applicant.decision());
  }

  @Test
  @Tag("CON-005")
  void auditNumbersOfCasesOpenedTogetherAreGivenOneAfterAnother() {
    var running =
        Stream.generate(Stack::applicant)
            .limit(6)
            .map(applicant ->
                CompletableFuture.runAsync(() -> openNow(applicant, UUID.randomUUID())))
            .toList();

    running.forEach(CompletableFuture::join);

    var numbers =
        owner()
            .sql(
                "select sequence_number from outbox_event where topic ="
                    + " 'review.audit-recorded.v1'")
            .query(Long.class)
            .list();
    assertThat(numbers).doesNotHaveDuplicates();
  }

  @Test
  @Tag("CON-002")
  @Tag("CON-003")
  @Tag("CON-007")
  @Tag("IDEM-003")
  void oneCommandHandledTwiceAtOnceLeavesOneCase() {
    for (int round = 0; round < 5; round++) {
      Applicant applicant = applicant();
      UUID command = UUID.randomUUID();
      others().delayed.put(applicant.decision().toString(), 300L);

      var one = CompletableFuture.runAsync(() -> openNow(applicant, command));
      var two = CompletableFuture.runAsync(() -> openNow(applicant, command));
      // The one that loses the insert fails and is delivered again.
      var unused = catchThrowable(() -> CompletableFuture.allOf(one, two).join());

      assertThat(rows("review_case", applicant.application())).isEqualTo(1);
      assertThat(audited(applicant.application())).containsExactly("case-opened");
    }
  }

  @Test
  @Tag("IDEM-005")
  void theSameCommandWithAnotherDecisionKeepsItsFirstCase() {
    Applicant applicant = applicant("face-uncertain");
    Applicant other = applicant("screening-match");
    UUID command = UUID.randomUUID();
    publish(REQUESTED, request(applicant, command));

    publish(REQUESTED, request(applicant.application(), command, other.decision()));

    assertThat(rows("review_case", applicant.application())).isEqualTo(1);
    assertThat(
            owner()
                .sql("select risk_reasons from review_case where application_id = :id")
                .param("id", applicant.application())
                .query(String.class)
                .single())
        .isEqualTo("face-uncertain");
  }

  @Test
  @Tag("DB-001")
  @Tag("DB-008")
  @Tag("DB-012")
  void theStoredRecordsBelongTogetherAndSayWhen() {
    Applicant applicant = applicant();
    String caseId = open(applicant);
    approve(caseId, applicant.application());

    var stored =
        owner()
            .sql(
                "select c.status || ' ' || p.reason_code || ' ' || p.proposer || ' ' ||"
                    + " p.confirmer || ' ' || count(*) || ' ' || c.created_by from review_case c"
                    + " join case_proposal p on p.case_id = c.case_id join case_assignment a on"
                    + " a.case_id = c.case_id where c.application_id = :id and c.created_at is not"
                    + " null and p.answered_at is not null and a.released_at is not null group by"
                    + " c.status, p.reason_code, p.proposer, p.confirmer, c.created_by")
            .param("id", applicant.application())
            .query(String.class)
            .single();

    assertThat(stored).isEqualTo("DECIDED identity-confirmed rita minh 2 review");
  }
}
