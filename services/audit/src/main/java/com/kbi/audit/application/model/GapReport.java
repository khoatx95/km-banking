package com.kbi.audit.application.model;

import com.kbi.audit.domain.SourceProgress;
import java.util.List;

/** Services with a lost audit number, and services without a recent checkpoint (FR-020). */
public record GapReport(List<SourceProgress> lost, List<String> silent) {
  /** Creates the gap report from its collaborators. */
  public GapReport {
    lost = List.copyOf(lost);
    silent = List.copyOf(silent);
  }
}
