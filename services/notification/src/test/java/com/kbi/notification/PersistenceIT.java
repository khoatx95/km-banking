package com.kbi.notification;

import static org.assertj.core.api.Assertions.assertThat;

import com.kbi.notification.application.model.Delivery;
import com.kbi.notification.application.port.in.ReceiptUseCase;
import com.kbi.notification.application.port.in.StatusUseCase;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** The stored messages when several things happen at once. */
class PersistenceIT extends Stack {
  @Autowired StatusUseCase statuses;
  @Autowired ReceiptUseCase receipts;

  @AfterEach
  void repair() {
    others().reset();
  }

  private Applicant completed() {
    Applicant applicant = applicant();
    statuses.changed(
        new Delivery(UUID.randomUUID(), applicant.application(), nextSequence()),
        "COMPLETED",
        true,
        Instant.now());
    return applicant;
  }

  @Test
  @Tag("CON-005")
  void auditNumbersOfMessagesSentTogetherAreGivenOneAfterAnother() {
    var applicants = Stream.generate(this::completed).limit(6).toList();

    var one = CompletableFuture.runAsync(this::dispatch);
    var two = CompletableFuture.runAsync(this::dispatch);
    CompletableFuture.allOf(one, two).join();

    var numbers =
        owner()
            .sql(
                "select sequence_number from outbox_event where topic ="
                    + " 'notification.audit-recorded.v1'")
            .query(Long.class)
            .list();
    assertThat(numbers).doesNotHaveDuplicates();
    assertThat(applicants).isNotEmpty();
  }

  @Test
  @Tag("CON-001")
  @Tag("CON-002")
  @Tag("CON-003")
  @Tag("CON-007")
  @Tag("IDEM-003")
  void twoDispatchersAtOnceSendEachMessageOnce() {
    for (int round = 0; round < 5; round++) {
      Applicant applicant = completed();
      others().delayed.put("/v1/email/", 200L);

      var one = CompletableFuture.runAsync(this::dispatch);
      var two = CompletableFuture.runAsync(this::dispatch);
      CompletableFuture.allOf(one, two).join();

      assertThat(others().sent(EMAIL, applicant.application())).hasSize(1);
      assertThat(tries(applicant.application(), "EMAIL")).containsExactly("SENT");
    }
  }

  @Test
  @Tag("IDEM-001")
  @Tag("IDEM-005")
  void repeatedReceiptKeepsTheFirstOne() {
    Applicant applicant = completed();
    UUID message = message(applicant.application());
    receipts.received(applicant.application(), message);
    String first = receiptAt(message);

    receipts.received(applicant.application(), message);

    assertThat(receiptAt(message)).isEqualTo(first);
    assertThat(tries(applicant.application(), "SMS")).containsExactly("RECEIVED");
  }

  @Test
  @Tag("DB-001")
  @Tag("DB-008")
  @Tag("DB-012")
  void theStoredRecordsBelongTogetherAndSayWhen() {
    Applicant applicant = completed();
    dispatch();

    var stored =
        owner()
            .sql(
                "select s.status || ' ' || m.kind || ' ' || a.state from application_status s"
                    + " join message m on m.application_id = s.application_id join"
                    + " delivery_attempt a on a.message_id = m.id where s.application_id = :id"
                    + " and a.channel = 'EMAIL' and m.created_at is not null and a.finished_at is"
                    + " not null")
            .param("id", applicant.application())
            .query(String.class)
            .single();

    assertThat(stored).isEqualTo("COMPLETED COMPLETED SENT");
  }

  private static String receiptAt(UUID message) {
    return owner()
        .sql("select receipt_at::text from message where id = :id")
        .param("id", message)
        .query(String.class)
        .single();
  }
}
