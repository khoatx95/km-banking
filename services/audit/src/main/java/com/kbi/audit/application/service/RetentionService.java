package com.kbi.audit.application.service;

import com.kbi.audit.application.port.in.RemoveExpiredPeriodsUseCase;
import com.kbi.audit.application.port.out.PeriodRemovalRepository;
import com.kbi.audit.application.port.out.UnitOfWork;
import com.kbi.audit.domain.AuditFact;
import com.kbi.audit.domain.Retention;
import java.time.Clock;
import java.time.YearMonth;
import java.util.List;

/** Removes expired months and records that it did (FR-024). */
public class RetentionService implements RemoveExpiredPeriodsUseCase {
  private final PeriodRemovalRepository periods;
  private final UnitOfWork unitOfWork;
  private final Journal journal;
  private final Clock clock;

  /** Creates the retention service from its collaborators. */
  public RetentionService(
      PeriodRemovalRepository periods, UnitOfWork unitOfWork, Journal journal, Clock clock) {
    this.periods = periods;
    this.unitOfWork = unitOfWork;
    this.journal = journal;
    this.clock = clock;
  }

  @Override
  public List<YearMonth> removeExpired() {
    List<YearMonth> removed =
        periods.removeEndedPeriods(clock.instant().minus(Retention.AFTER_DECISION));
    for (YearMonth month : removed) {
      unitOfWork.execute(() -> {
        journal.write(
            new AuditFact(
                "audit", "audit-period-removed", "COMPLETED", List.of(), null, month.toString()),
            null);
        return month;
      });
    }
    return removed;
  }
}
