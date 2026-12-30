package com.kbi.provisioning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.kbi.provisioning.application.model.Delivery;
import com.kbi.provisioning.application.port.in.ProvisionUseCase;
import com.kbi.provisioning.domain.Command;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** What is stored, and what stays true when two things happen at once. */
class PersistenceIT extends Stack {
  @Autowired ProvisionUseCase provisioning;

  @AfterEach
  void repair() {
    others().reset();
  }

  private void provisionNow(Applicant applicant, UUID command) {
    provisioning.provision(
        new Delivery(UUID.randomUUID(), applicant.application(), nextSequence()),
        new Command(command, applicant.decision(), DIGEST, Instant.now()));
  }

  @Test
  @Tag("CON-005")
  void auditNumbersOfAccountsOpenedTogetherAreGivenOneAfterAnother() {
    var running =
        Stream.generate(this::approved).limit(6).toList().stream()
            .map(applicant ->
                CompletableFuture.runAsync(() -> provisionNow(applicant, UUID.randomUUID())))
            .toList();

    running.forEach(CompletableFuture::join);

    var numbers =
        owner()
            .sql(
                "select sequence_number from outbox_event where topic ="
                    + " 'provisioning.audit-recorded.v1'")
            .query(Long.class)
            .list();
    assertThat(numbers).doesNotHaveDuplicates();
  }

  // PRD-001 NFR-005
  @Test
  @Tag("CON-002")
  @Tag("CON-003")
  @Tag("CON-007")
  @Tag("IDEM-003")
  void oneCommandHandledTwiceAtOnceCreatesOneCustomerAndOneAccount() {
    for (int round = 0; round < 5; round++) {
      Applicant applicant = approved();
      UUID command = UUID.randomUUID();
      others().delayed.put("/v1/core-banking/reference-searches", 300L);

      var one = CompletableFuture.runAsync(() -> provisionNow(applicant, command));
      var two = CompletableFuture.runAsync(() -> provisionNow(applicant, command));
      // The one that loses the insert of the first request fails and is delivered again.
      var unused = catchThrowable(() -> CompletableFuture.allOf(one, two).join());

      assertThat(others().bank("customers", applicant.application())).hasSize(1);
      assertThat(others().bank("accounts", applicant.application())).hasSize(1);
      assertThat(tries(applicant.application())).containsExactly("account-created");
    }
  }

  @Test
  @Tag("IDEM-005")
  void theSameCommandAfterItsResultKeepsTheFirstAccount() {
    Applicant applicant = approved();
    UUID command = UUID.randomUUID();
    provisionNow(applicant, command);
    String account = others().records.get(applicant.application().toString()).account();

    provisionNow(applicant, command);

    assertThat(others().records.get(applicant.application().toString()).account())
        .isEqualTo(account);
    assertThat(rows("provisioning_request", applicant.application())).isEqualTo(1);
    assertThat(events(applicant.application(), CREATED_TOPIC)).hasSize(2);
  }

  @Test
  @Tag("DB-001")
  @Tag("DB-008")
  @Tag("DB-012")
  void theStoredRecordsBelongTogetherAndSayWhen() {
    Applicant applicant = approved();
    provision(applicant);

    var stored =
        owner()
            .sql(
                "select r.state || ' ' || r.tries || ' ' || a.outcome from provisioning_request r"
                    + " join provisioning_attempt a on a.application_id = r.application_id"
                    + " join application_proof p on p.application_id = r.application_id"
                    + " where r.application_id = :id and r.created_at is not null and"
                    + " a.finished_at is not null and p.signed_at is not null")
            .param("id", applicant.application())
            .query(String.class)
            .single();

    assertThat(stored).isEqualTo("COMPLETED 1 account-created");
  }
}
