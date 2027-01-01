package com.kbi.onboarding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kbi.onboarding.application.port.in.CheckpointUseCase;
import com.kbi.onboarding.application.port.in.CleanUpUseCase;
import com.kbi.onboarding.application.port.in.EraseExpiredUseCase;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Timers, erasure at the end of the record period, the checkpoint and the clean-up. */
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
  private UUID ended() {
    UUID application = draft();
    assertThat(step(application, "cancellations", "end", "").status()).isEqualTo(200);
    periodOver(application);
    return application;
  }

  private void periodOver(UUID application) {
    owner()
        .sql(
            "update retention_state set status_ends_at = now() - interval '1 day' where"
                + " application_id = :id")
        .param("id", application)
        .update();
  }

  @Test
  @Tag("JOB-001")
  @Tag("JOB-002")
  void onlyDueTimersActAndOnlyOnTheirApplications() {
    UUID due = draft();
    UUID later = draft();

    timePasses(due);

    assertThat(status(due)).isEqualTo("EXPIRED");
    assertThat(status(later)).isEqualTo("DRAFT");
    assertThat(dueWork.runDue()).isZero();
  }

  @Test
  @Tag("JOB-004")
  @Tag("JOB-005")
  void runsAtTheSameTimeApplyEachTimerOnce() {
    UUID application = draft();
    owner()
        .sql("update workflow_timer set due_at = now() where application_id = :id")
        .param("id", application)
        .update();

    var first = CompletableFuture.supplyAsync(dueWork::runDue);
    var second = CompletableFuture.supplyAsync(dueWork::runDue);
    first.join();
    second.join();

    assertThat(status(application)).isEqualTo("EXPIRED");
    assertThat(audited(application)).filteredOn("status-changed"::equals).hasSize(1);
  }

  @Test
  @Tag("JOB-003")
  @Tag("JOB-007")
  void failedRunIsRolledBackAndDoneByTheNextRun() {
    UUID application = draft();
    owner().sql("revoke insert on outbox_event from onboarding_app").update();
    try {
      assertThatThrownBy(() -> timePasses(application)).isInstanceOf(RuntimeException.class);
      assertThat(status(application)).isEqualTo("DRAFT");
      assertThat(rows("workflow_timer", application)).isEqualTo(1);
    } finally {
      owner().sql("grant insert on outbox_event to onboarding_app").update();
    }

    dueWork.runDue();

    assertThat(status(application)).isEqualTo("EXPIRED");
  }

  @Test
  @Tag("DB-002")
  @Tag("DB-003")
  @Tag("DB-004")
  void theRecordsOfAnEndedApplicationAreErasedAndOthersAreNot() {
    final UUID other = draft();
    UUID application = ended();
    UUID held = ended();
    publish(HOLD_TOPIC, hold(held, nextSequence(), "PLACE"));

    erasure.eraseExpired();

    assertThat(erased(application)).isTrue();
    assertThat(rows("application_workflow", application)).isZero();
    assertThat(rows("workflow_transition", application)).isZero();
    assertThat(rows("step_request", application)).isZero();
    assertThat(audited(application)).endsWith("application-erased");
    assertThat(api().get(path(application, ""), customer(application)).status()).isEqualTo(404);
    assertThat(status(other)).isEqualTo("DRAFT");
    assertThat(erased(held)).isFalse();
    assertThat(erasure.eraseExpired()).isZero();

    publish(HOLD_TOPIC, hold(held, nextSequence(), "LIFT"));
    erasure.eraseExpired();

    assertThat(erased(held)).isTrue();
  }

  @Test
  @Tag("JOB-006")
  void thePeriodAfterClosingStartsAtTheBankStartOfTheDay() {
    UUID application = completed();

    publish(CLOSED_TOPIC, closed(application, "2019-01-01"));

    assertThat(
            owner()
                .sql("select closed_ends_at from retention_state where application_id = :id")
                .param("id", application)
                .query(OffsetDateTime.class)
                .single()
                .toInstant())
        // Midnight of 1 January 2019 in Ho Chi Minh City, and 1827 days later.
        .isEqualTo(Instant.parse("2024-01-01T17:00:00Z"));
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
    draft();

    checkpoint.checkpoint();

    var latest =
        owner()
            .sql(
                "select payload from outbox_event where topic ="
                    + " 'onboarding.audit-checkpointed.v1' order by created_at desc limit 1")
            .query(String.class)
            .single();
    var event = Events.JSON.readTree(latest);
    assertThat(Contracts.problems("asyncapi.yaml", "AuditCheckpointed", event)).isEmpty();
    assertThat(event.get("data").get("highestSequence").asLong())
        .isEqualTo(
            owner().sql("select last_sequence from audit_sequence").query(Long.class).single());
  }
}
