package com.kbi.console.application.model;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One entry of the audit log. It holds codes and identifiers, never data of a customer.
 *
 * @param source the service that wrote it
 * @param occurredAt when it happened
 * @param applicationId the application, if it is about one
 * @param actor who acted
 * @param action what was done
 * @param outcome how it ended
 * @param reasonCodes why
 * @param ruleVersion the version of the rule that decided, if one did
 * @param reference another identifier that belongs to the action
 */
public record AuditEntry(
    String source,
    Instant occurredAt,
    @Nullable UUID applicationId,
    String actor,
    String action,
    String outcome,
    List<String> reasonCodes,
    @Nullable String ruleVersion,
    @Nullable String reference) {
  /** Keeps an unchangeable copy of the codes. */
  public AuditEntry {
    reasonCodes = List.copyOf(reasonCodes);
  }
}
