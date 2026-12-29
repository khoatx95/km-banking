package com.kbi.audit.application.port.in;

import com.kbi.audit.application.model.GapReport;

/** Finds lost audit events and services that stopped reporting (FR-020). */
public interface DetectGapsUseCase {
  /** The services with a lost number and the silent ones. */
  GapReport detect();
}
