package com.kbi.audit.domain;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** One audit event of a service, before it has a place in the chain. */
public record AuditEvent(
    UUID eventId,
    Origin origin,
    Instant occurredAt,
    @Nullable UUID applicationId,
    @Nullable String traceId,
    AuditFact fact) {
  /** Normalizes the values. */
  public AuditEvent {
    // The database keeps microseconds, so the hash is taken over what can be read back.
    occurredAt = occurredAt.truncatedTo(ChronoUnit.MICROS);
  }
}
