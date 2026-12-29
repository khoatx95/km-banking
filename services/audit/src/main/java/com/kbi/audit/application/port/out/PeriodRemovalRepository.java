package com.kbi.audit.application.port.out;

import java.time.Instant;
import java.time.YearMonth;
import java.util.List;

/** Removes whole periods, through the only role that may (FR-024). */
public interface PeriodRemovalRepository {
  /** Removes, oldest first, the months before {@code before} whose records have all ended. */
  List<YearMonth> removeEndedPeriods(Instant before);
}
