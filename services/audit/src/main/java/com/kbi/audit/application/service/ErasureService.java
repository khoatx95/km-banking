package com.kbi.audit.application.service;

import com.kbi.audit.application.model.OverdueErasure;
import com.kbi.audit.application.port.in.MonitorErasureUseCase;
import com.kbi.audit.application.port.in.RecordLifecycleUseCase;
import com.kbi.audit.application.port.out.AuditSignals;
import com.kbi.audit.application.port.out.RetentionRepository;
import com.kbi.audit.application.port.out.UnitOfWork;
import com.kbi.audit.domain.AuditFact;
import com.kbi.audit.domain.Retention;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Follows the end of each application's period and the confirmations of its erasure. */
public class ErasureService implements MonitorErasureUseCase, RecordLifecycleUseCase {
  static final Duration DEADLINE = Duration.ofHours(24);

  private final UnitOfWork unitOfWork;
  private final RetentionRepository retention;
  private final Journal journal;
  private final AuditSignals signals;
  private final Clock clock;
  private final Set<String> erasers;

  /** Creates the erasure service from its collaborators. */
  public ErasureService(
      UnitOfWork unitOfWork,
      RetentionRepository retention,
      Journal journal,
      AuditSignals signals,
      Clock clock,
      List<String> erasers) {
    this.unitOfWork = unitOfWork;
    this.retention = retention;
    this.journal = journal;
    this.signals = signals;
    this.clock = clock;
    this.erasers = Set.copyOf(erasers);
  }

  @Override
  public void statusChanged(UUID applicationId, String status, boolean decided, Instant at) {
    Retention.endOf(status, decided, at).ifPresent(end -> ends(applicationId, end));
  }

  @Override
  public void accountClosed(UUID applicationId, LocalDate closedOn) {
    ends(
        applicationId,
        closedOn.atStartOfDay(ZoneOffset.UTC).toInstant().plus(Retention.AFTER_DECISION));
  }

  @Override
  public List<OverdueErasure> check() {
    if (erasers.isEmpty()) {
      return List.of();
    }
    Instant now = clock.instant();
    List<OverdueErasure> overdue =
        unitOfWork.execute(() -> {
          List<OverdueErasure> late = new ArrayList<>();
          for (Map.Entry<UUID, Instant> due : retention.due(now).entrySet()) {
            Set<String> done = retention.erasers(due.getKey());
            Set<String> missing = new HashSet<>(erasers);
            missing.removeAll(done);
            if (missing.isEmpty()) {
              complete(due.getKey(), done, now);
            } else if (due.getValue().plus(DEADLINE).isBefore(now)) {
              late.add(new OverdueErasure(due.getKey(), missing));
            }
          }
          return late;
        });
    signals.erasuresOverdue(overdue.size());
    return overdue;
  }

  private void ends(UUID applicationId, Instant end) {
    unitOfWork.execute(() -> {
      retention.ends(applicationId, end);
      return applicationId;
    });
  }

  private void complete(UUID applicationId, Set<String> services, Instant now) {
    retention.completed(applicationId, now);
    journal.write(
        new AuditFact(
            "audit",
            "erasure-completed",
            "COMPLETED",
            services.stream().sorted().toList(),
            null,
            null),
        applicationId);
  }
}
