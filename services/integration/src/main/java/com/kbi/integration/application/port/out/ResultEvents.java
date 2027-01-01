package com.kbi.integration.application.port.out;

import com.kbi.integration.domain.Outcome;
import com.kbi.integration.domain.StoredOperation;

/** The results that arrive later, published through the outbox. */
public interface ResultEvents {
  /** Publishes {@code integration.<capability>-completed.v1}. */
  void completed(StoredOperation operation, Outcome outcome);
}
