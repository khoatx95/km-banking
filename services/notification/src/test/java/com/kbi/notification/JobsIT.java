package com.kbi.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kbi.notification.application.port.in.CheckpointUseCase;
import com.kbi.notification.application.port.in.CleanUpUseCase;
import com.kbi.notification.application.port.in.EraseExpiredUseCase;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Erasure at the end of the record period, the checkpoint and the clean-up. */
class JobsIT extends Stack {
  @Autowired EraseExpiredUseCase erasure;
  @Autowired CleanUpUseCase cleanUp;
  @Autowired CheckpointUseCase checkpoint;

  private boolean erased(UUID application) {
    return owner()
            .sql(
                "select count(*) from retention_state where application_id = :id"
                    + " and erased_at is not null")
            .param("id", application)
            .query(Long.class)
            .single()
        == 1;
  }

  /** A cancelled application whose period ended long ago. */
  private Applicant ended() {
    Applicant applicant = applicant();
    changes(applicant.application(), "CANCELLED");
    owner()
        .sql(
            "update retention_state set status_ends_at = now() - interval '1 day' where"
                + " application_id = :id")
        .param("id", applicant.application())
        .update();
    return applicant;
  }

  @Test
  @Tag("DB-002")
  @Tag("DB-003")
  @Tag("DB-004")
  @Tag("JOB-001")
  @Tag("JOB-002")
  void theRecordsOfAnEndedApplicationAreErasedAndOthersAreNot() {
    Applicant other = applicant();
    changes(other.application(), "SIGNING_PENDING");
    Applicant gone = ended();
    Applicant held = ended();
    publish(HOLD_TOPIC, hold(held.application(), nextSequence(), "PLACE"));

    erasure.eraseExpired();

    assertThat(erased(gone.application())).isTrue();
    assertThat(rows("message", gone.application())).isZero();
    assertThat(rows("application_status", gone.application())).isZero();
    assertThat(audited(gone.application())).endsWith("application-erased");
    assertThat(rows("message", other.application())).isEqualTo(1);
    assertThat(erased(held.application())).isFalse();
    assertThat(erasure.eraseExpired()).isZero();

    publish(HOLD_TOPIC, hold(held.application(), nextSequence(), "LIFT"));
    erasure.eraseExpired();

    assertThat(erased(held.application())).isTrue();
  }

  @Test
  @Tag("JOB-004")
  @Tag("JOB-005")
  void runsAtTheSameTimeEraseEachApplicationOnce() {
    Applicant applicant = ended();

    var first = CompletableFuture.supplyAsync(erasure::eraseExpired);
    var second = CompletableFuture.supplyAsync(erasure::eraseExpired);
    first.join();
    second.join();

    assertThat(audited(applicant.application()))
        .filteredOn("application-erased"::equals)
        .hasSize(1);
  }

  @Test
  @Tag("JOB-003")
  @Tag("JOB-007")
  void failedRunIsRolledBackAndDoneByTheNextRun() {
    Applicant applicant = ended();
    owner().sql("revoke insert on outbox_event from notification_app").update();
    try {
      assertThatThrownBy(() -> erasure.eraseExpired()).isInstanceOf(RuntimeException.class);
      assertThat(erased(applicant.application())).isFalse();
      assertThat(rows("message", applicant.application())).isEqualTo(1);
    } finally {
      owner().sql("grant insert on outbox_event to notification_app").update();
    }

    erasure.eraseExpired();

    assertThat(erased(applicant.application())).isTrue();
  }

  @Test
  @Tag("JOB-006")
  void thePeriodAfterClosingStartsAtTheBankStartOfTheDay() {
    Applicant applicant = applicant();
    changes(applicant.application(), "COMPLETED");

    publish(ACCOUNT_CLOSED, accountClosed(applicant.application()));

    assertThat(
            owner()
                .sql("select closed_ends_at from retention_state where application_id = :id")
                .param("id", applicant.application())
                .query(OffsetDateTime.class)
                .single()
                .toInstant())
        // The start of the closing day in Ho Chi Minh City, and 1827 days later.
        .isEqualTo(
            LocalDate.parse("2026-01-01")
                .atStartOfDay(ZoneId.of("Asia/Ho_Chi_Minh"))
                .toInstant()
                .plus(Duration.ofDays(1827)));
  }

  @Test
  @Tag("IDEM-004")
  void processedEventsAreForgottenAfterTheirPeriod() {
    UUID old = UUID.randomUUID();
    UUID recent = UUID.randomUUID();
    owner()
        .sql(
            "insert into inbox_event (event_id, created_at) values (:old, now() - interval"
                + " '15 days'), (:recent, now() - interval '13 days')")
        .param("old", old)
        .param("recent", recent)
        .update();

    cleanUp.cleanUp();

    assertThat(
            owner()
                .sql("select event_id from inbox_event where event_id in (:old, :recent)")
                .param("old", old)
                .param("recent", recent)
                .query(UUID.class)
                .list())
        .containsExactly(recent);
  }

  @Test
  @Tag("CONTRACT-005")
  void theCheckpointNamesTheHighestNumberByItsContract() {
    changes(applicant().application(), "COMPLETED");
    dispatch();

    checkpoint.checkpoint();

    var latest =
        owner()
            .sql(
                "select payload from outbox_event where topic ="
                    + " 'notification.audit-checkpointed.v1' order by created_at desc limit 1")
            .query(String.class)
            .single();
    var event = Events.JSON.readTree(latest);
    assertThat(Contracts.problems("asyncapi.yaml", "AuditCheckpointed", event)).isEmpty();
    assertThat(event.get("data").get("highestSequence").asLong())
        .isEqualTo(
            owner().sql("select last_sequence from audit_sequence").query(Long.class).single());
  }
}
