package com.kbi.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The service stops at each point of the replacement (PRD-005 AC-017): the database drops the
 * connection of the transaction at that write, which is what the death of the process does to it.
 */
class ReplacementIT extends RecoveryStack {
  /** Every write of the replacement, in no particular order. */
  private record Point(String table, String operation) {}

  private static final List<Point> POINTS =
      List.of(
          new Point("revoked_credential", "insert"),
          new Point("device_binding", "update"),
          new Point("credential", "update"),
          new Point("credential_suspension", "update"),
          new Point("recovery_credential", "delete"),
          new Point("recovery", "update"),
          new Point("recovery_transition", "insert"),
          new Point("outbox_event", "insert"));

  private static void stopAt(Point point, String application) {
    owner()
        .sql(
            "create or replace function stop_the_process() returns trigger language plpgsql"
                + " security definer as $$ begin perform nextval('stops'); perform"
                + " pg_terminate_backend(pg_backend_pid()); return null; end $$")
        .update();
    // Only the writes of this replacement: a timer of another test goes on.
    String column = "outbox_event".equals(point.table()) ? "message_key" : "application_id::text";
    String row = "delete".equals(point.operation()) ? "old" : "new";
    String condition =
        switch (point.table()) {
          case "recovery_credential", "recovery_transition" -> "true";
          default -> row + "." + column + " = '" + application + "'";
        };
    owner()
        .sql(
            "create trigger stop after "
                + point.operation()
                + " on "
                + point.table()
                + " for each row when ("
                + condition
                + ") execute function stop_the_process()")
        .update();
  }

  private static long stops() {
    // A sequence keeps its value although the transaction that moved it was lost.
    return owner()
        .sql("select case when is_called then last_value else 0 end from stops")
        .query(Long.class)
        .single();
  }

  /** PRD-005 AC-017, NFR-004, NFR-005. */
  @Test
  @Tag("FLOW-004")
  @Tag("CONS-004")
  @Tag("TX-002")
  void stoppingAtAnyWriteOfTheReplacementLeavesExactlyOneSetOfCredentials() {
    owner().sql("create sequence if not exists stops").update();
    Applicant applicant = completed();
    final var application = applicant.application();
    Phone fresh = new Phone();
    Recovering recovery = started(applicant, fresh);
    submit(recovery);
    checked(recovery, "PASSED");
    awaitStatus(recovery, "WAITING");

    for (Point point : POINTS) {
      long before = stops();
      stopAt(point, application.toString());
      try {
        owner()
            .sql(
                "insert into recovery_timer (recovery_id, kind, due_at) values (:id,"
                    + " 'REPLACEMENT', now()) on conflict (recovery_id, kind) do update set due_at"
                    + " = now()")
            .param("id", recovery.id())
            .update();
        await().alias(point.table()).atMost(Duration.ofSeconds(60)).until(() -> stops() > before);
        // Nothing of the replacement is kept.
        assertThat(statusOf(recovery.id())).as(point.table()).isEqualTo("WAITING");
        assertThat(deviceKeyOf(application)).isEqualTo(applicant.phone().deviceKey());
        assertThat(activeCredentials(application)).isEqualTo(2);
        assertThat(rows("revoked_credential", application)).isZero();
        assertThat(events(application, REPLACED)).isEmpty();
      } finally {
        owner().sql("drop trigger stop on " + point.table()).update();
      }
    }

    // After the restart the due timer is still there and fires.
    awaitStatus(recovery, "COMPLETED");
    assertThat(deviceKeyOf(application)).isEqualTo(fresh.deviceKey());
    assertThat(activeCredentials(application)).isEqualTo(2);
    assertThat(rows("revoked_credential", application)).isEqualTo(2);
    assertThat(events(application, REPLACED)).hasSize(1);
    assertThat(authentication(application, fresh, 1)).isEqualTo("ACCEPTED");
  }
}
