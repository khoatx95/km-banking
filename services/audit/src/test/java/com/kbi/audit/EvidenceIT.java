package com.kbi.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.kbi.audit.application.port.in.DetectGapsUseCase;
import com.kbi.audit.application.port.in.SignChainUseCase;
import com.kbi.audit.application.port.in.VerifyChainUseCase;
import com.kbi.audit.application.port.out.SignatureStore;
import com.kbi.audit.application.port.out.SigningKey;
import io.micrometer.core.instrument.MeterRegistry;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;

/** Signing, verification and gap detection against the real database and key service. */
class EvidenceIT extends Stack {
  @Autowired SignChainUseCase signing;
  @Autowired VerifyChainUseCase verification;
  @Autowired DetectGapsUseCase gaps;
  @Autowired SignatureStore signatures;
  @Autowired SigningKey key;
  @Autowired MeterRegistry metrics;

  @Test
  @Tag("JOB-001")
  @Tag("JOB-002")
  @Tag("JOB-004")
  @Tag("JOB-006")
  @Tag("JOB-007")
  @Tag("EXT-001")
  @Tag("EXT-003")
  @Tag("EXT-004")
  @Tag("EXT-005")
  void theDayIsSignedOnceInUtcAndTheChainVerifies() throws IOException {
    recorded(UUID.randomUUID(), "check-completed");
    LocalDate today = LocalDate.now(ZoneOffset.UTC);
    Path file = SIGNATURES.resolve(today + ".json");

    signing.signToday();
    String written = Files.readString(file);
    recorded(UUID.randomUUID(), "later-step");
    signing.signToday();

    // Signing again leaves the file of the day as it was.
    assertThat(Files.readString(file)).isEqualTo(written);
    var signature = signatures.all().getLast();
    assertThat(signature.date()).isEqualTo(today);
    assertThat(signature.signature()).startsWith("vault:v1:");
    assertThat(key.verify(signature.signedText(), signature.signature())).isTrue();
    assertThat(key.verify(signature.signedText() + "x", signature.signature())).isFalse();
    var result = verification.verify();
    assertThat(result.difference()).isNull();
    assertThat(result.checkedTo()).isPositive();

    // A rotated key still verifies what the version before it signed.
    Containers.exec(Containers.BAO, "bao", "write", "-f", "transit/keys/audit-signing/rotate");
    assertThat(key.verify(signature.signedText(), signature.signature())).isTrue();
  }

  @Test
  @Tag("JOB-005")
  void runsThatSignTheSameDayAtOnceLeaveOneSignature() throws IOException {
    Path today = SIGNATURES.resolve(LocalDate.now(ZoneOffset.UTC) + ".json");
    Files.deleteIfExists(today);
    var runs = new java.util.ArrayList<java.util.concurrent.CompletableFuture<Void>>();
    for (int run = 0; run < 8; run++) {
      runs.add(java.util.concurrent.CompletableFuture.runAsync(signing::signToday));
    }

    runs.forEach(java.util.concurrent.CompletableFuture::join);

    assertThat(today).exists();
    assertThat(verification.verify().passed()).isTrue();
  }

  @Test
  @Tag("AUDIT-04")
  void changeByAdministratorIsReportedAtItsPosition() {
    UUID application = UUID.randomUUID();
    recorded(application, "decision-made");
    long position =
        runtime()
            .sql("select entry_position from audit_entry where application_id = :id")
            .param("id", application)
            .query(Long.class)
            .single();
    double failures = metrics.counter("kbi.audit.verification.failures").count();
    change(position, "REJECTED");
    try {
      var result = verification.verify();

      assertThat(result.passed()).isFalse();
      assertThat(result.difference().position()).isEqualTo(position);
      assertThat(metrics.counter("kbi.audit.verification.failures").count())
          .isEqualTo(failures + 1);
    } finally {
      change(position, "COMPLETED");
    }
    assertThat(verification.verify().passed()).isTrue();
  }

  @Test
  @Tag("AUDIT-04")
  void changedSignatureFileIsReported() throws IOException {
    signing.signToday();
    Path file = SIGNATURES.resolve(LocalDate.now(ZoneOffset.UTC) + ".json");
    String original = Files.readString(file);
    Files.writeString(file, original.replaceFirst("\"hash\":\"..", "\"hash\":\"zz"));
    try {
      assertThat(verification.verify().difference().reason())
          .isEqualTo("a signature does not verify");
    } finally {
      Files.writeString(file, original);
    }
    assertThat(verification.verify().passed()).isTrue();
  }

  @Test
  @Tag("DB-004")
  void theRuntimeRoleCanNeitherChangeNorRemoveAnEntry() {
    recorded(UUID.randomUUID(), "check-completed");
    for (String forbidden :
        new String[] {
          "update audit_entry set outcome = 'X'",
          "delete from audit_entry",
          "truncate audit_entry",
          "drop table audit_entry_default",
          "select * from remove_ended_periods(now())"
        }) {
      assertThatThrownBy(() -> runtime().sql(forbidden).update())
          .as(forbidden)
          .isInstanceOf(DataAccessException.class);
    }
  }

  @Test
  @Tag("JOB-001")
  @Tag("JOB-004")
  void lostAuditNumberIsFoundAfterTwoMinutes() {
    // The integration service is used by this test only, so its numbers are its own.
    publish(1);
    publish(3);
    Events.publish(
        "integration.audit-checkpointed.v1",
        Events.envelope(
            "integration", "audit-checkpointed", 1, null, java.util.Map.of("highestSequence", 4)));
    org.awaitility.Awaitility.await()
        .atMost(java.time.Duration.ofSeconds(30))
        .until(() -> highest() == 4 && complete() == 1);

    assertThat(gaps.detect().lost()).isEmpty();
    owner()
        .sql(
            "update source_state set missing_since = now() - interval '3 minutes'"
                + " where source_service = 'integration'")
        .update();
    var report = gaps.detect();

    assertThat(report.lost())
        .singleElement()
        .satisfies(lost -> {
          assertThat(lost.service()).isEqualTo("integration");
          assertThat(lost.complete() + 1).isEqualTo(2);
        });
    assertThat(metrics.get("kbi.audit.sequence.gaps").gauge().value()).isEqualTo(1);

    publish(2);
    publish(4);
    org.awaitility.Awaitility.await()
        .atMost(java.time.Duration.ofSeconds(30))
        .until(() -> complete() == 4);
    assertThat(gaps.detect().lost()).isEmpty();
    assertThat(metrics.get("kbi.audit.sequence.gaps").gauge().value()).isZero();
  }

  private void publish(long sequence) {
    Events.publish(
        "integration.audit-recorded.v1",
        Events.audit("integration", sequence, null, "provider-called"));
  }

  private long complete() {
    return progress("complete_sequence");
  }

  private long highest() {
    return progress("highest_sequence");
  }

  private long progress(String column) {
    return runtime()
        .sql(
            "select coalesce(max("
                + column
                + "), 0) from source_state where source_service = 'integration'")
        .query(Long.class)
        .single();
  }

  private void change(long position, String outcome) {
    owner()
        .sql("update audit_entry set outcome = :outcome where entry_position = :position")
        .param("outcome", outcome)
        .param("position", position)
        .update();
  }
}
