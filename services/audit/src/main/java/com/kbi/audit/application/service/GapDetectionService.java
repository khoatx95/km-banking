package com.kbi.audit.application.service;

import com.kbi.audit.application.model.GapReport;
import com.kbi.audit.application.port.in.DetectGapsUseCase;
import com.kbi.audit.application.port.out.AuditSignals;
import com.kbi.audit.application.port.out.SourceRepository;
import com.kbi.audit.application.port.out.UnitOfWork;
import com.kbi.audit.domain.SourceProgress;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Raises a gap after 2 minutes and a silent service after 5 (SAD-003). */
public class GapDetectionService implements DetectGapsUseCase {
  static final Duration PATIENCE = Duration.ofMinutes(2);
  static final Duration SILENCE = Duration.ofMinutes(5);

  private final UnitOfWork unitOfWork;
  private final SourceRepository sources;
  private final AuditSignals signals;
  private final Clock clock;
  private final List<String> services;
  private final Instant watchingSince;

  /** Creates the gap detection service from its collaborators. */
  public GapDetectionService(
      UnitOfWork unitOfWork,
      SourceRepository sources,
      AuditSignals signals,
      Clock clock,
      List<String> services) {
    this.unitOfWork = unitOfWork;
    this.sources = sources;
    this.signals = signals;
    this.clock = clock;
    this.services = List.copyOf(services);
    this.watchingSince = clock.instant();
  }

  @Override
  public GapReport detect() {
    Instant now = clock.instant();
    GapReport report =
        unitOfWork.execute(() -> {
          Map<String, SourceProgress> known = sources.progress();
          List<SourceProgress> lost = new ArrayList<>();
          List<String> silent = new ArrayList<>();
          for (String service : services) {
            SourceProgress progress =
                known.getOrDefault(service, SourceProgress.unheard(service)).observedAt(now);
            sources.observed(progress);
            if (progress.lost(now, PATIENCE)) {
              lost.add(progress);
            }
            if (progress.silent(now, SILENCE, watchingSince)) {
              silent.add(service);
            }
          }
          return new GapReport(lost, silent);
        });
    signals.gaps(report.lost().size(), report.silent().size());
    return report;
  }
}
