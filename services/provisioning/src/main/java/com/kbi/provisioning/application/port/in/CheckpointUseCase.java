package com.kbi.provisioning.application.port.in;

/** Telling the audit service how far the audit events go (PRD-003 FR-020). */
public interface CheckpointUseCase {
  /** Publishes the highest committed audit number. */
  void checkpoint();
}
