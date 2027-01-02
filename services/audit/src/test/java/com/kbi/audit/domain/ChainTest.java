package com.kbi.audit.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ChainTest {
  private static final Instant NOW = Instant.parse("2026-03-01T10:00:00.123456789Z");

  @Test
  void appendedEntriesContinueTheChain() {
    var entries = Chain.extend(ChainHead.GENESIS, List.of(event("one"), event("two")), NOW);

    assertThat(entries).extracting(ChainedEntry::position).containsExactly(1L, 2L);
    assertThat(entries.get(1).previousHash()).isEqualTo(entries.get(0).hash());
    assertThat(entries.get(0).recordedAt()).isEqualTo(Instant.parse("2026-03-01T10:00:00.123456Z"));
    assertThat(Chain.check(ChainHead.GENESIS, entries)).isEmpty();
  }

  @Test
  void theHashCoversEveryFieldOfAnEntry() {
    var event = event("one");
    var original = Chain.extend(ChainHead.GENESIS, List.of(event), NOW).getFirst();
    var fact = event.fact();
    var changes =
        List.of(
            with(event, new AuditFact("x", "one", "DONE", List.of("A"), "v1", "r1")),
            with(event, new AuditFact("a", "x", "DONE", List.of("A"), "v1", "r1")),
            with(event, new AuditFact("a", "one", "x", List.of("A"), "v1", "r1")),
            with(event, new AuditFact("a", "one", "DONE", List.of("B"), "v1", "r1")),
            with(event, new AuditFact("a", "one", "DONE", List.of("A"), null, "r1")),
            with(event, new AuditFact("a", "one", "DONE", List.of("A"), "v1", null)),
            new AuditEvent(
                event.eventId(),
                new Origin("risk", 1),
                event.occurredAt(),
                event.applicationId(),
                event.traceId(),
                fact),
            new AuditEvent(
                event.eventId(), event.origin(), event.occurredAt(), null, event.traceId(), fact));

    for (AuditEvent changed : changes) {
      var forged =
          new ChainedEntry(
              1, changed, original.recordedAt(), original.previousHash(), original.hash());
      assertThat(Chain.check(ChainHead.GENESIS, List.of(forged)))
          .hasValueSatisfying(
              difference -> assertThat(difference.reason()).contains("differs from its hash"));
    }
  }

  @Test
  void removedOrRelinkedEntryIsFoundAtItsPosition() {
    var entries =
        new ArrayList<>(
            Chain.extend(
                ChainHead.GENESIS, List.of(event("one"), event("two"), event("three")), NOW));
    entries.remove(1);

    assertThat(Chain.check(ChainHead.GENESIS, entries))
        .hasValue(new ChainBreak(2, "an entry is missing"));
    var elsewhere = new ChainHead(0, "0".repeat(63) + "1", ChainHead.GENESIS.recordedAt());
    assertThat(Chain.check(elsewhere, entries))
        .hasValue(new ChainBreak(1, "the link to the previous entry differs"));
  }

  @Test
  void recordingTimesNeverGoBack() {
    var later = new ChainHead(3, "f".repeat(64), NOW.plusSeconds(60));

    var entries = Chain.extend(later, List.of(event("one")), NOW);

    assertThat(entries.getFirst().recordedAt()).isEqualTo(NOW.plusSeconds(60));
  }

  @Test
  void quotesAndControlCharactersCannotImitateAnotherField() {
    var plain =
        with(event("one"), new AuditFact("a\",\"action\":\"x", "y", "D", List.of(), null, null));
    var split = with(plain, new AuditFact("a", "x", "D", List.of(), null, null));

    assertThat(Chain.extend(ChainHead.GENESIS, List.of(plain), NOW).getFirst().hash())
        .isNotEqualTo(Chain.extend(ChainHead.GENESIS, List.of(split), NOW).getFirst().hash());
  }

  private static AuditEvent event(String action) {
    return new AuditEvent(
        UUID.randomUUID(),
        new Origin("screening", 1),
        NOW,
        UUID.randomUUID(),
        "trace",
        new AuditFact("a", action, "DONE", List.of("A"), "v1", "r1"));
  }

  private static AuditEvent with(AuditEvent event, AuditFact fact) {
    return new AuditEvent(
        event.eventId(),
        event.origin(),
        event.occurredAt(),
        event.applicationId(),
        event.traceId(),
        fact);
  }

  @Test
  void theHashOfKnownEntryNeverChanges() {
    var event =
        new AuditEvent(
            UUID.fromString("00000000-0000-0000-0000-000000000001"),
            new Origin("risk", 5),
            Instant.parse("2026-03-01T10:00:00Z"),
            UUID.fromString("00000000-0000-0000-0000-000000000002"),
            null,
            new AuditFact("a", "decided", "DONE", List.of("A", "B"), "v1", null));
    var recorded = Instant.parse("2026-03-01T10:00:01Z");

    assertThat(Chain.hash("0".repeat(64), 1, event, recorded))
        .isEqualTo("676138d737c3e0f8a2d612c3382a58c04306df33cc247a3556ca44ba7c6bfa1c");
  }

  @Test
  void theHashCoversTheEntryBefore() {
    var event = event("one");

    assertThat(Chain.hash("0".repeat(64), 1, event, NOW))
        .isNotEqualTo(Chain.hash("1".repeat(64), 1, event, NOW));
  }

  @Test
  void theDailySignatureCoversTheDayThePositionAndTheHash() {
    var signature = new DailySignature(LocalDate.parse("2026-03-01"), 42, "abc", "s");

    assertThat(signature.signedText()).isEqualTo("kbi-audit|2026-03-01|42|abc");
  }
}
