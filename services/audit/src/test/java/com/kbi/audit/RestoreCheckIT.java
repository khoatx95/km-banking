package com.kbi.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kbi.audit.application.port.in.SignChainUseCase;
import com.kbi.audit.bootstrap.RestoreCheckApplication;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** The check of a restored backup, run as the restore drill runs it: its own process entry. */
class RestoreCheckIT extends Stack {
  @Autowired SignChainUseCase signing;

  @Test
  @Tag("AUDIT-04")
  void checksTheCopyWithoutWritingToIt() {
    recorded(UUID.randomUUID(), "check-completed");
    signing.signToday();
    long entries = count();

    check(Instant.now());

    assertThat(count()).isEqualTo(entries);
  }

  @Test
  @Tag("AUDIT-04")
  void changedEntryFailsTheCheck() {
    UUID application = UUID.randomUUID();
    recorded(application, "decision-made");
    change(application, "REJECTED");
    try {
      assertThatThrownBy(() -> check(Instant.now()))
          .isInstanceOf(IllegalStateException.class)
          .hasMessageContaining("failed the check");
    } finally {
      change(application, "COMPLETED");
    }
    check(Instant.now());
  }

  @Test
  @Tag("AUDIT-04")
  void signatureOfDayBeforeTheBackupMustBeInsideTheCopy() throws IOException {
    // Today's signature must cover an entry of this test, whatever other tests signed before.
    recorded(UUID.randomUUID(), "check-completed");
    Path file = SIGNATURES.resolve(LocalDate.now(ZoneOffset.UTC) + ".json");
    Files.deleteIfExists(file);
    signing.signToday();
    String original = Files.readString(file);
    long position =
        runtime().sql("select last_position from chain_head").query(Long.class).single();
    // What a backup that lost its last entries looks like: the head is before the signed one.
    owner().sql("update chain_head set last_position = 0").update();
    try {
      // Signed after the backup was taken: the copy cannot hold it.
      check(Instant.now().minus(2, ChronoUnit.DAYS));
      assertThatThrownBy(() -> check(Instant.now().plus(2, ChronoUnit.DAYS)))
          .isInstanceOf(IllegalStateException.class);
    } finally {
      owner()
          .sql("update chain_head set last_position = :position")
          .param("position", position)
          .update();
      assertThat(Files.readString(file)).isEqualTo(original);
    }
  }

  private void check(Instant takenAt) {
    var arguments = new ArrayList<String>();
    arguments.add(takenAt.toString());
    Settings.of("audit", SIGNATURES)
        .forEach((name, value) -> arguments.add("--" + name + "=" + value));
    RestoreCheckApplication.main(arguments.toArray(String[]::new));
  }

  private long count() {
    return runtime().sql("select count(*) from audit_entry").query(Long.class).single();
  }

  private void change(UUID application, String outcome) {
    owner()
        .sql("update audit_entry set outcome = :outcome where application_id = :id")
        .param("outcome", outcome)
        .param("id", application)
        .update();
  }
}
