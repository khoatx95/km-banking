package com.kbi.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kbi.document.application.port.in.CheckpointUseCase;
import com.kbi.document.application.port.in.CleanUpUseCase;
import com.kbi.document.application.port.in.DeleteObjectsUseCase;
import com.kbi.document.application.port.in.EraseExpiredUseCase;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;

/** Erasure at the end of the record period, the checkpoint and the clean-up. */
class JobsIT extends Stack {
  @Autowired EraseExpiredUseCase erasure;
  @Autowired DeleteObjectsUseCase deletions;
  @Autowired CleanUpUseCase cleanUp;
  @Autowired CheckpointUseCase checkpoint;
  @Autowired S3Client store;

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

  private boolean kept(String key) {
    try {
      store.headObject(request -> request.bucket(Containers.BUCKET).key(key));
      return true;
    } catch (NoSuchKeyException missing) {
      return false;
    }
  }

  private record Filed(UUID application, UUID file) {}

  private Filed filed() {
    UUID application = applicant();
    return new Filed(application, stored(application, "SELFIE", jpeg()));
  }

  /** A cancelled application whose period ended long ago. */
  private Filed ended() {
    Filed filed = filed();
    publish(STATUS, statusChanged(filed.application(), "CANCELLED", nextSequence()));
    owner()
        .sql(
            "update retention_state set status_ends_at = now() - interval '1 day' where"
                + " application_id = :id")
        .param("id", filed.application())
        .update();
    return filed;
  }

  @Test
  @Tag("DB-002")
  @Tag("DB-003")
  @Tag("DB-004")
  @Tag("JOB-001")
  @Tag("JOB-002")
  void theRecordsOfAnEndedApplicationAreErasedAndOthersAreNot() {
    final Filed other = filed();
    Filed gone = ended();
    Filed held = ended();
    publish(HOLD_TOPIC, hold(held.application(), nextSequence(), "PLACE"));
    grant(ekyc(), gone.application(), gone.file(), "ekyc");
    final String goneObject = objectOf(gone.file());
    final String otherObject = objectOf(other.file());

    erasure.eraseExpired();

    assertThat(erased(gone.application())).isTrue();
    assertThat(rows("stored_file", gone.application())).isZero();
    assertThat(rows("read_grant", gone.application())).isZero();
    // The data key goes first: what is still in the object store can no longer be read.
    assertThat(rows("application_key", gone.application())).isZero();
    assertThat(kept(goneObject)).isTrue();
    assertThat(audited(gone.application())).endsWith("application-erased");
    assertThat(rows("stored_file", other.application())).isEqualTo(1);
    assertThat(erased(held.application())).isFalse();
    assertThat(erasure.eraseExpired()).isZero();

    assertThat(deletions.deletePending()).isPositive();

    assertThat(kept(goneObject)).isFalse();
    assertThat(kept(otherObject)).isTrue();
    assertThat(deletions.deletePending()).isZero();

    publish(HOLD_TOPIC, hold(held.application(), nextSequence(), "LIFT"));
    erasure.eraseExpired();

    assertThat(erased(held.application())).isTrue();
  }

  @Test
  @Tag("JOB-004")
  @Tag("JOB-005")
  void runsAtTheSameTimeEraseEachApplicationOnce() {
    Filed filed = ended();

    var first = CompletableFuture.supplyAsync(erasure::eraseExpired);
    var second = CompletableFuture.supplyAsync(erasure::eraseExpired);
    first.join();
    second.join();

    assertThat(audited(filed.application())).filteredOn("application-erased"::equals).hasSize(1);
  }

  @Test
  @Tag("JOB-003")
  @Tag("JOB-007")
  void failedRunIsRolledBackAndDoneByTheNextRun() {
    Filed filed = ended();
    owner().sql("revoke insert on outbox_event from document_app").update();
    try {
      assertThatThrownBy(() -> erasure.eraseExpired()).isInstanceOf(RuntimeException.class);
      assertThat(erased(filed.application())).isFalse();
      assertThat(rows("stored_file", filed.application())).isEqualTo(1);
    } finally {
      owner().sql("grant insert on outbox_event to document_app").update();
    }

    erasure.eraseExpired();

    assertThat(erased(filed.application())).isTrue();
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
    filed();

    checkpoint.checkpoint();

    var latest =
        owner()
            .sql(
                "select payload from outbox_event where topic ="
                    + " 'document.audit-checkpointed.v1' order by created_at desc limit 1")
            .query(String.class)
            .single();
    var event = Events.JSON.readTree(latest);
    assertThat(Contracts.problems("asyncapi.yaml", "AuditCheckpointed", event)).isEmpty();
    assertThat(event.get("data").get("highestSequence").asLong())
        .isEqualTo(
            owner().sql("select last_sequence from audit_sequence").query(Long.class).single());
  }
}
