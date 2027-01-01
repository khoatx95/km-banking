package com.kbi.notification.application.port.out;

import com.kbi.notification.domain.AuditFact;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * The audit events of this service (PRD-003 FR-015). Writing one locks the number of the service,
 * so it comes last in a transaction.
 */
public interface AuditTrail {
  /** Writes the event into the outbox of the current transaction. */
  void write(AuditFact fact, @Nullable UUID applicationId);

  /** Writes the highest committed audit number into the outbox. */
  void checkpoint();
}
