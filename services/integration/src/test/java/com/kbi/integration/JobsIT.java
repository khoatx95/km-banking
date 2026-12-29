package com.kbi.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kbi.integration.application.port.in.CheckpointUseCase;
import com.kbi.integration.application.port.in.CleanUpUseCase;
import com.kbi.integration.application.port.in.EraseExpiredUseCase;
import com.kbi.integration.application.port.in.ResolveStaleUseCase;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Unknown operations, erasure at the end of the record period, checkpoint and clean-up. */
class JobsIT extends Stack {
  @Autowired EraseExpiredUseCase erasure;
  @Autowired CleanUpUseCase cleanUp;
  @Autowired CheckpointUseCase checkpoint;
  @Autowired ResolveStaleUseCase stale;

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

  private void running(UUID application, String reference, String age) {
    owner()
        .sql(
            "insert into provider_operation (operation_id, application_id, operation_name,"
                + " safe_to_repeat, provider_name, caller, caller_reference, started_at) values"
                + " (gen_random_uuid(), :application, 'CREATE_ACCOUNT', false, 'simulator',"
                + " 'provisioning', :reference, now() - cast(:age as interval))")
        .param("application", application)
        .param("reference", reference)
        .param("age", age)
        .update();
  }

  @Test
  @Tag("JOB-001")
  @Tag("JOB-007")
  void operationLeftRunningByStoppedProcessBecomesUnknownOnce() {
    UUID application = UUID.randomUUID();
    running(application, "left-" + application, "5 minutes");
    running(application, "live-" + application, "10 seconds");

    var first = CompletableFuture.supplyAsync(stale::resolveStale);
    var second = CompletableFuture.supplyAsync(stale::resolveStale);
    first.join();
    second.join();

    assertThat(audited(application)).containsExactly("provider-create-account OUTCOME_UNKNOWN");
    var repeated = call(ACCOUNT, application, "left-" + application);
    assertThat(repeated.status()).isEqualTo(504);
    var running = call(ACCOUNT, application, "live-" + application);
    assertThat(running.status()).isEqualTo(504);
    assertThat(Simulator.requests("left-" + application)).isEmpty();
  }

  @Test
  @Tag("DB-002")
  @Tag("DB-004")
  @Tag("DB-003")
  void theRecordsOfAnEndedApplicationAreErasedAndOthersAreNot() {
    UUID other = UUID.randomUUID();
    call(SEARCH, other, "other-" + other);
    UUID application = ended();

    erasure.eraseExpired();

    assertThat(erased(application)).isTrue();
    assertThat(rows("provider_operation", application)).isZero();
    assertThat(audited(application)).endsWith("application-erased COMPLETED");
    assertThat(rows("provider_operation", other)).isEqualTo(1);
  }

  @Test
  @Tag("JOB-002")
  void heldOrNotEndedApplicationIsKept() {
    UUID held = ended();
    publish(HOLD_TOPIC, hold(held, nextSequence(), "PLACE"));
    UUID recent = UUID.randomUUID();
    call(SEARCH, recent, "recent-" + recent);
    publish(STATUS_TOPIC, status(recent, nextSequence(), "REJECTED", true, null));

    erasure.eraseExpired();

    assertThat(erased(held)).isFalse();
    assertThat(erased(recent)).isFalse();

    publish(HOLD_TOPIC, hold(held, nextSequence(), "LIFT"));
    erasure.eraseExpired();

    assertThat(erased(held)).isTrue();
  }

  @Test
  @Tag("JOB-006")
  void thePeriodAfterClosingStartsAtTheBankStartOfTheDay() {
    UUID application = UUID.randomUUID();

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
  @Tag("JOB-003")
  @Tag("TX-002")
  @Tag("TX-003")
  void erasureThatFailsIsRolledBackAndDoneByTheNextRun() {
    UUID application = ended();
    owner().sql("revoke insert on outbox_event from integration_app").update();
    try {
      assertThatThrownBy(() -> erasure.eraseExpired()).isInstanceOf(RuntimeException.class);

      assertThat(erased(application)).isFalse();
      assertThat(rows("provider_operation", application)).isEqualTo(1);
    } finally {
      owner().sql("grant insert on outbox_event to integration_app").update();
    }

    erasure.eraseExpired();

    assertThat(erased(application)).isTrue();
  }

  @Test
  @Tag("JOB-005")
  @Tag("JOB-004")
  void runsAtTheSameTimeEraseEachApplicationOnce() {
    UUID application = ended();

    var first = CompletableFuture.supplyAsync(erasure::eraseExpired);
    var second = CompletableFuture.supplyAsync(erasure::eraseExpired);
    int total = first.join() + second.join();

    assertThat(total).isGreaterThanOrEqualTo(1);
    assertThat(audited(application)).filteredOn("application-erased COMPLETED"::equals).hasSize(1);
    assertThat(erasure.eraseExpired()).isZero();
    cleanUp.cleanUp();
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
  void theCheckpointNamesTheHighestNumberByItsContract() {
    UUID application = UUID.randomUUID();
    call(SEARCH, application, "checkpoint-" + application);

    checkpoint.checkpoint();

    var latest =
        owner()
            .sql(
                "select payload from outbox_event where topic ="
                    + " 'integration.audit-checkpointed.v1' order by created_at desc limit 1")
            .query(String.class)
            .single();
    var event = Events.JSON.readTree(latest);
    assertThat(Contracts.problems("asyncapi.yaml", "AuditCheckpointed", event)).isEmpty();
    assertThat(event.get("data").get("highestSequence").asLong())
        .isEqualTo(
            owner().sql("select last_sequence from audit_sequence").query(Long.class).single());
  }
}
