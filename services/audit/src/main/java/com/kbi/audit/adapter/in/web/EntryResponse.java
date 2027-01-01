package com.kbi.audit.adapter.in.web;

import com.kbi.audit.domain.AuditEvent;
import com.kbi.audit.domain.AuditFact;
import com.kbi.audit.domain.ChainedEntry;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** One entry as an auditor sees it. */
public record EntryResponse(
    long position,
    UUID eventId,
    String source,
    Instant occurredAt,
    Instant recordedAt,
    @Nullable UUID applicationId,
    String actor,
    String action,
    String outcome,
    List<String> reasonCodes,
    @Nullable String ruleVersion,
    @Nullable String reference,
    @Nullable String traceId) {

  static EntryResponse of(ChainedEntry entry) {
    AuditEvent event = entry.event();
    AuditFact fact = event.fact();
    return new EntryResponse(
        entry.position(),
        event.eventId(),
        event.origin().service(),
        event.occurredAt(),
        entry.recordedAt(),
        event.applicationId(),
        fact.actor(),
        fact.action(),
        fact.outcome(),
        fact.reasonCodes(),
        fact.ruleVersion(),
        fact.reference(),
        event.traceId());
  }
}
