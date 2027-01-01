package com.kbi.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kbi.application.application.port.in.CheckpointUseCase;
import com.kbi.application.application.port.in.CleanUpUseCase;
import com.kbi.application.application.port.in.EraseExpiredUseCase;
import java.time.Instant;
import java.time.OffsetDateTime;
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

  @Test
  @Tag("JOB-001")
  @Tag("DB-002")
  @Tag("DB-004")
  @Tag("DB-003")
  void theRecordsOfAnEndedApplicationAreErasedAndOthersAreNot() {
    final UUID other = withData();
    UUID application = ended();

    erasure.eraseExpired();

    assertThat(erased(application)).isTrue();
    assertThat(rows("consent", application)).isZero();
    assertThat(rows("customer_data_version", application)).isZero();
    assertThat(rows("request_key", application)).isZero();
    assertThat(audited(application)).endsWith("application-erased");
    assertThat(data(application).status()).isEqualTo(404);
    assertThat(consent(application, PROCESSING, "after").status()).isEqualTo(404);
    assertThat(rows("consent", other)).isEqualTo(2);
    assertThat(data(other).status()).isEqualTo(200);
  }

  @Test
  @Tag("JOB-002")
  void anApplicationThatIsHeldNotEndedOrOpenIsKept() {
    UUID held = ended();
    publish(HOLD_TOPIC, hold(held, nextSequence(), "PLACE"));
    UUID recent = withData();
    publish(STATUS_TOPIC, status(recent, nextSequence(), "REJECTED", true, null));
    UUID open = withData();
    publish(STATUS_TOPIC, status(open, nextSequence(), "COMPLETED", true, "2019-01-01T00:00:00Z"));

    erasure.eraseExpired();

    assertThat(erased(held)).isFalse();
    assertThat(erased(recent)).isFalse();
    assertThat(erased(open)).isFalse();
    assertThat(rows("customer_data_version", held)).isEqualTo(1);

    publish(HOLD_TOPIC, hold(held, nextSequence(), "LIFT"));
    erasure.eraseExpired();

    assertThat(erased(held)).isTrue();
  }

  @Test
  @Tag("JOB-006")
  void thePeriodAfterClosingStartsAtTheBankStartOfTheDay() {
    UUID application = withData();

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
  @Tag("JOB-007")
  void anErasureThatFailsIsRolledBackAndDoneByTheNextRun() {
    UUID application = ended();
    owner().sql("revoke insert on outbox_event from application_app").update();
    try {
      assertThatThrownBy(() -> erasure.eraseExpired()).isInstanceOf(RuntimeException.class);

      assertThat(erased(application)).isFalse();
      assertThat(rows("customer_data_version", application)).isEqualTo(1);
      assertThat(rows("consent", application)).isEqualTo(2);
    } finally {
      owner().sql("grant insert on outbox_event to application_app").update();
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
    assertThat(audited(application)).filteredOn("application-erased"::equals).hasSize(1);
    assertThat(erasure.eraseExpired()).isZero();
    cleanUp.cleanUp();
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
  @Tag("CONTRACT-005")
  void theCheckpointNamesTheHighestNumberByItsContract() {
    withData();

    checkpoint.checkpoint();

    var latest =
        owner()
            .sql(
                "select payload from outbox_event where topic ="
                    + " 'application.audit-checkpointed.v1' order by created_at desc limit 1")
            .query(String.class)
            .single();
    var event = Events.JSON.readTree(latest);
    assertThat(Contracts.problems("asyncapi.yaml", "AuditCheckpointed", event)).isEmpty();
    assertThat(event.get("data").get("highestSequence").asLong())
        .isEqualTo(
            owner().sql("select last_sequence from audit_sequence").query(Long.class).single());
  }
}
