package com.kbi.audit.application.port.in;

import com.kbi.audit.application.model.OverdueErasure;
import java.util.List;

/** Completes erasures that every service confirmed and reports the late ones (FR-023). */
public interface MonitorErasureUseCase {
  /** Completes confirmed erasures and returns the overdue ones. */
  List<OverdueErasure> check();
}
