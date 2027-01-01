package com.kbi.integration.application.port.out;

import com.kbi.integration.domain.Operation;
import com.kbi.integration.domain.Outcome;
import java.time.Duration;

/** Operational metrics; never carries data of an operation. */
public interface Signals {
  /** An operation ended. */
  void finished(Operation operation, Outcome outcome, Duration took);

  /** A callback was refused. */
  void callbackRejected(String reason);

  /** The records of an ended application were erased. */
  void erased();
}
