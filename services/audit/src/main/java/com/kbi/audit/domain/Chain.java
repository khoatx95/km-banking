package com.kbi.audit.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

/** The hash chain over the entries (FR-018): extends it and checks it (FR-019). */
public final class Chain {
  private Chain() {}

  /** The entries that append {@code events} after {@code head}. */
  public static List<ChainedEntry> extend(ChainHead head, List<AuditEvent> events, Instant now) {
    Instant recordedAt = now.truncatedTo(ChronoUnit.MICROS);
    if (recordedAt.isBefore(head.recordedAt())) {
      // Recording times never go back, so that a month of entries is one run of positions.
      recordedAt = head.recordedAt();
    }
    List<ChainedEntry> entries = new ArrayList<>(events.size());
    long position = head.position();
    String previous = head.hash();
    for (AuditEvent event : events) {
      position++;
      String hash = hash(previous, position, event, recordedAt);
      entries.add(new ChainedEntry(position, event, recordedAt, previous, hash));
      previous = hash;
    }
    return entries;
  }

  /** The first difference in {@code entries}, which must continue {@code from}. */
  public static Optional<ChainBreak> check(ChainHead from, List<ChainedEntry> entries) {
    long expected = from.position() + 1;
    String previous = from.hash();
    for (ChainedEntry entry : entries) {
      if (entry.position() != expected) {
        return Optional.of(new ChainBreak(expected, "an entry is missing"));
      }
      if (!entry.previousHash().equals(previous)) {
        return Optional.of(new ChainBreak(expected, "the link to the previous entry differs"));
      }
      String hash = hash(previous, expected, entry.event(), entry.recordedAt());
      if (!entry.hash().equals(hash)) {
        return Optional.of(new ChainBreak(expected, "the entry differs from its hash"));
      }
      previous = hash;
      expected++;
    }
    return Optional.empty();
  }

  static String hash(String previousHash, long position, AuditEvent event, Instant recordedAt) {
    AuditFact fact = event.fact();
    String canonical =
        new CanonicalJson()
            .number("position", position)
            .text("eventId", event.eventId())
            .text("source", event.origin().service())
            .number("sequence", event.origin().sequence())
            .text("occurredAt", event.occurredAt())
            .text("recordedAt", recordedAt)
            .text("applicationId", event.applicationId())
            .text("traceId", event.traceId())
            .text("actor", fact.actor())
            .text("action", fact.action())
            .text("outcome", fact.outcome())
            .list("reasonCodes", fact.reasonCodes())
            .text("ruleVersion", fact.ruleVersion())
            .text("reference", fact.reference())
            .end();
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      digest.update(previousHash.getBytes(StandardCharsets.US_ASCII));
      return HexFormat.of().formatHex(digest.digest(canonical.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException missing) {
      throw new IllegalStateException("SHA-256 is required of every Java platform", missing);
    }
  }
}
