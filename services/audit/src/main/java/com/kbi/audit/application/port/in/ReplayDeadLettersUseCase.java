package com.kbi.audit.application.port.in;

/** An operator has the dead letters processed again (FR-009). */
public interface ReplayDeadLettersUseCase {
  /** Starts the replay, naming the operator who asked. */
  void replay(String operator);
}
