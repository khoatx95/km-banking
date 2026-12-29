package com.kbi.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.kbi.audit.application.port.in.CleanUpUseCase;
import com.kbi.audit.application.port.in.MonitorErasureUseCase;
import com.kbi.audit.application.port.in.RemoveExpiredPeriodsUseCase;
import com.kbi.audit.application.port.in.VerifyChainUseCase;
import com.kbi.audit.application.port.out.LedgerHistory;
import com.kbi.audit.application.port.out.LedgerRepository;
import com.kbi.audit.application.port.out.UnitOfWork;
import com.kbi.audit.domain.AuditEvent;
import com.kbi.audit.domain.AuditFact;
import com.kbi.audit.domain.Chain;
import com.kbi.audit.domain.Origin;
import io.micrometer.core.instrument.MeterRegistry;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Record periods, erasure confirmations, removal of old months and clean-up. */
@SpringBootTest(
    classes = com.kbi.audit.bootstrap.AuditApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class RetentionIT {
  private static final Path SIGNATURES = Settings.temporaryDirectory();

  @Autowired MonitorErasureUseCase erasure;
  @Autowired CleanUpUseCase cleanUp;
  @Autowired MeterRegistry metrics;

  @DynamicPropertySource
  static void settings(DynamicPropertyRegistry registry) {
    var settings = Instances.settings("audit_retention_test", SIGNATURES);
    settings.remove("server.port");
    settings.forEach((name, value) -> registry.add(name, () -> value));
  }

  @Test
  @Tag("DB-002")
  void theEndOfAnApplicationStartsItsPeriod() {
    Instant at = Instant.now().truncatedTo(ChronoUnit.SECONDS);
    UUID rejected = UUID.randomUUID();
    UUID draft = UUID.randomUUID();
    final UUID closed = UUID.randomUUID();
    UUID open = UUID.randomUUID();

    status(open, "IN_REVIEW", false, at);
    status(rejected, "REJECTED", true, at);
    status(draft, "EXPIRED", false, at);
    Events.publish(
        "provisioning.account-closed.v1",
        Events.envelope(
            "provisioning", "account-closed", 1, closed, Map.of("closedOn", "2026-03-01")));

    await()
        .atMost(Duration.ofSeconds(30))
        .until(() -> ends(rejected) != null && ends(draft) != null && ends(closed) != null);
    assertThat(ends(rejected)).isEqualTo(at.plus(1827, ChronoUnit.DAYS));
    assertThat(ends(draft)).isEqualTo(at.plus(30, ChronoUnit.DAYS));
    assertThat(ends(closed))
        .isEqualTo(
            LocalDate.of(2026, 3, 1)
                .atStartOfDay(ZoneOffset.UTC)
                .toInstant()
                .plus(1827, ChronoUnit.DAYS));
    assertThat(ends(open)).isNull();
  }

  @Test
  @Tag("JOB-001")
  @Tag("JOB-004")
  void erasureNotConfirmedInTimeIsReportedAndOtherwiseCompleted() {
    UUID application = UUID.randomUUID();
    owner()
        .sql(
            "insert into retention_state (application_id, ends_at) values (:id, now() -"
                + " interval '25 hours')")
        .param("id", application)
        .update();

    assertThat(erasure.check())
        .anySatisfy(late -> {
          assertThat(late.applicationId()).isEqualTo(application);
          assertThat(late.missing()).containsExactlyInAnyOrder("application", "document");
        });
    assertThat(metrics.get("kbi.audit.erasure.overdue").gauge().value()).isPositive();

    erased(application, "application", 1);
    erased(application, "document", 1);
    await().atMost(Duration.ofSeconds(30)).until(() -> confirmations(application) == 2);

    assertThat(erasure.check()).noneMatch(late -> late.applicationId().equals(application));
    assertThat(
            owner()
                .sql(
                    "select reason_codes from audit_entry where application_id = :id and"
                        + " action_code = 'erasure-completed'")
                .param("id", application)
                .query(String.class)
                .single())
        .isEqualTo("application,document");
  }

  @Test
  @Tag("MIG-004")
  @Tag("DB-004")
  void monthsOfEndedApplicationsAreRemovedAndTheRestStillVerifies() {
    // Recording times never go back, so old months need a log that has no entry yet.
    var settings = Instances.settings("audit_removal", Settings.temporaryDirectory());
    // The events of the other tests must not reach this log.
    settings.put("spring.kafka.consumer.auto-offset-reset", "latest");
    try (var instance = Instances.start(settings)) {
      removesOldMonths(
          instance.getBean(LedgerRepository.class),
          instance.getBean(LedgerHistory.class),
          instance.getBean(UnitOfWork.class),
          instance.getBean(VerifyChainUseCase.class),
          instance.getBean(RemoveExpiredPeriodsUseCase.class));
    }
  }

  private void removesOldMonths(
      LedgerRepository ledger,
      LedgerHistory history,
      UnitOfWork unitOfWork,
      VerifyChainUseCase verification,
      RemoveExpiredPeriodsUseCase removal) {
    JdbcClient owner = owner("audit_removal");
    UUID ended = UUID.randomUUID();
    UUID held = UUID.randomUUID();
    owner
        .sql(
            "create table audit_entry_2019_01 partition of audit_entry for values from"
                + " ('2019-01-01') to ('2019-02-01')")
        .update();
    owner
        .sql(
            "create table audit_entry_2019_02 partition of audit_entry for values from"
                + " ('2019-02-01') to ('2019-03-01')")
        .update();
    final long january = recordedAt(ledger, unitOfWork, ended, "2019-01-15T10:00:00Z");
    recordedAt(ledger, unitOfWork, held, "2019-02-15T10:00:00Z");
    recordedAt(ledger, unitOfWork, UUID.randomUUID(), Instant.now().toString());
    owner
        .sql(
            "insert into retention_state (application_id, ends_at, legal_hold) values"
                + " (:ended, now() - interval '1 day', false), (:held, now() - interval '1 day',"
                + " true)")
        .param("ended", ended)
        .param("held", held)
        .update();
    assertThat(verification.verify().passed()).isTrue();

    List<YearMonth> removed = removal.removeExpired();

    assertThat(removed).containsExactly(YearMonth.of(2019, 1));
    assertThat(entries(owner, ended)).isZero();
    // The month with the held application stays.
    assertThat(entries(owner, held)).isEqualTo(1);
    assertThat(history.anchor().position()).isEqualTo(january);
    var result = verification.verify();
    assertThat(result.difference()).isNull();
    assertThat(removal.removeExpired()).isEmpty();
  }

  @Test
  @Tag("IDEM-004")
  void processedAndPublishedMessagesAreKeptForTheirPeriod() {
    UUID old = UUID.randomUUID();
    UUID recent = UUID.randomUUID();
    String inbox =
        "insert into inbox_event (event_id, created_at, updated_at) values (:id, now() -"
            + " cast(:age as interval), now())";
    owner().sql(inbox).param("id", old).param("age", "15 days").update();
    owner().sql(inbox).param("id", recent).param("age", "13 days").update();

    cleanUp.cleanUp();

    assertThat(
            owner()
                .sql("select event_id from inbox_event where event_id in (:ids)")
                .param("ids", List.of(old, recent))
                .query(UUID.class)
                .list())
        .containsExactly(recent);
  }

  /** Records an entry through the ledger as it would have been recorded at that time. */
  private long recordedAt(
      LedgerRepository ledger, UnitOfWork unitOfWork, UUID application, String time) {
    Instant at = Instant.parse(time).truncatedTo(ChronoUnit.MICROS);
    var event =
        new AuditEvent(
            UUID.randomUUID(),
            new Origin("audit", at.toEpochMilli()),
            at,
            application,
            null,
            new AuditFact("system", "test-entry", "COMPLETED", List.of(), null, null));
    return unitOfWork.execute(() -> {
      var entries = Chain.extend(ledger.lockHead(), List.of(event), at);
      ledger.append(entries);
      return entries.getFirst().position();
    });
  }

  private void status(UUID application, String status, boolean decided, Instant at) {
    var event =
        Events.envelope(
            "onboarding",
            "status-changed",
            1,
            application,
            Map.of("status", status, "decisionMade", decided));
    event.put("time", at.toString());
    Events.publish("onboarding.status-changed.v1", event);
  }

  private void erased(UUID application, String service, long sequence) {
    Events.publish(
        service + ".audit-recorded.v1",
        Events.audit(service, 1_000_000 + sequence, application, "application-erased"));
  }

  private static JdbcClient owner() {
    return owner("audit_retention_test");
  }

  private static JdbcClient owner(String database) {
    return JdbcClient.create(
        new DriverManagerDataSource(
            Containers.POSTGRES.getJdbcUrl().replace("/audit?", "/" + database + "?"),
            "audit",
            "owner-password"));
  }

  private @org.jspecify.annotations.Nullable Instant ends(UUID application) {
    return owner()
        .sql("select ends_at from retention_state where application_id = :id")
        .param("id", application)
        .query((row, number) -> row.getTimestamp(1).toInstant())
        .optional()
        .orElse(null);
  }

  private long confirmations(UUID application) {
    return owner()
        .sql("select count(*) from erasure_confirmation where application_id = :id")
        .param("id", application)
        .query(Long.class)
        .single();
  }

  private long entries(JdbcClient owner, UUID application) {
    return owner
        .sql("select count(*) from audit_entry where application_id = :id")
        .param("id", application)
        .query(Long.class)
        .single();
  }
}
