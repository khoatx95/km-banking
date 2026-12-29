package com.kbi.audit.application.port.out;

import com.kbi.audit.domain.LegalHoldRequest;

/** Publishes a confirmed change to every service, in the same transaction (FR-002, FR-026). */
public interface HoldEventPublisher {
  /** Queues the change for publication. */
  void changed(LegalHoldRequest request);
}
