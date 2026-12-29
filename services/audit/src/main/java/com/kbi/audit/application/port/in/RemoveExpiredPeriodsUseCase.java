package com.kbi.audit.application.port.in;

import java.time.YearMonth;
import java.util.List;

/** Removes whole months of the log whose records have all ended (FR-024). */
public interface RemoveExpiredPeriodsUseCase {
  /** Removes the ended months and returns them. */
  List<YearMonth> removeExpired();
}
