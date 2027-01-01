package com.kbi.audit.application.port.in;

/** Notes the highest audit number a service says it committed (FR-020). */
public interface RecordCheckpointUseCase {
  /** Records a checkpoint of a service. */
  void checkpoint(String service, long committed);
}
