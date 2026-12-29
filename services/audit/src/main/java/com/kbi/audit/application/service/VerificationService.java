package com.kbi.audit.application.service;

import com.kbi.audit.application.model.VerificationResult;
import com.kbi.audit.application.port.in.VerifyChainUseCase;
import com.kbi.audit.application.port.out.AuditSignals;
import com.kbi.audit.application.port.out.LedgerHistory;
import com.kbi.audit.application.port.out.LedgerRepository;
import com.kbi.audit.application.port.out.SignatureStore;
import com.kbi.audit.application.port.out.SigningKey;
import com.kbi.audit.application.port.out.UnitOfWork;
import com.kbi.audit.domain.AuditFact;
import com.kbi.audit.domain.Chain;
import com.kbi.audit.domain.ChainBreak;
import com.kbi.audit.domain.ChainHead;
import com.kbi.audit.domain.ChainedEntry;
import com.kbi.audit.domain.DailySignature;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

/** Walks the chain and checks every signature against it (FR-019). */
public class VerificationService implements VerifyChainUseCase {
  private static final int BATCH = 1000;

  private final LedgerRepository ledger;
  private final LedgerHistory history;
  private final SignatureStore signatures;
  private final SigningKey key;
  private final UnitOfWork unitOfWork;
  private final Journal journal;
  private final AuditSignals signals;
  private final Clock clock;

  /** Creates the verification service from its collaborators. */
  public VerificationService(
      LedgerRepository ledger,
      LedgerHistory history,
      SignatureStore signatures,
      SigningKey key,
      UnitOfWork unitOfWork,
      Journal journal,
      AuditSignals signals,
      Clock clock) {
    this.ledger = ledger;
    this.history = history;
    this.signatures = signatures;
    this.key = key;
    this.unitOfWork = unitOfWork;
    this.journal = journal;
    this.signals = signals;
    this.clock = clock;
  }

  @Override
  public VerificationResult verify() {
    ChainHead anchor = history.anchor();
    ChainHead head = ledger.head();
    Optional<ChainBreak> difference =
        chain(anchor, head).or(() -> signed(anchor, head)).or(() -> missingDays(anchor));
    VerificationResult result = new VerificationResult(head.position(), difference.orElse(null));
    String outcome = result.passed() ? "PASSED" : "FAILED";
    List<String> reasons =
        difference.map(found -> List.of("POSITION-" + found.position())).orElse(List.of());
    unitOfWork.execute(() -> {
      journal.write(new AuditFact("audit", "chain-verified", outcome, reasons, null, null), null);
      return outcome;
    });
    if (!result.passed()) {
      signals.verificationFailed();
    }
    return result;
  }

  private Optional<ChainBreak> chain(ChainHead anchor, ChainHead head) {
    ChainHead from = anchor;
    while (from.position() < head.position()) {
      List<ChainedEntry> entries = history.after(from.position(), BATCH);
      if (entries.isEmpty()) {
        return Optional.of(new ChainBreak(from.position() + 1, "the last entries are missing"));
      }
      Optional<ChainBreak> difference = Chain.check(from, entries);
      if (difference.isPresent()) {
        return difference;
      }
      ChainedEntry last = entries.getLast();
      from = new ChainHead(last.position(), last.hash(), last.recordedAt());
    }
    return Optional.empty();
  }

  private Optional<ChainBreak> signed(ChainHead anchor, ChainHead head) {
    for (DailySignature signature : signatures.all()) {
      long position = signature.position();
      if (!key.verify(signature.signedText(), signature.signature())) {
        return Optional.of(new ChainBreak(position, "a signature does not verify"));
      }
      if (position > head.position() && position > ledger.head().position()) {
        return Optional.of(new ChainBreak(position, "signed entries are missing"));
      }
      Optional<String> stored = hashAt(anchor, position);
      if (stored.isPresent() && !stored.get().equals(signature.hash())) {
        return Optional.of(new ChainBreak(position, "the entry differs from its signed hash"));
      }
    }
    return Optional.empty();
  }

  /** The hash now stored at a position; none for a position inside the removed periods. */
  private Optional<String> hashAt(ChainHead anchor, long position) {
    if (position == anchor.position()) {
      return Optional.of(anchor.hash());
    }
    if (position < anchor.position()) {
      return Optional.empty();
    }
    return history.at(position).map(ChainedEntry::hash);
  }

  private Optional<ChainBreak> missingDays(ChainHead anchor) {
    LocalDate today = LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC);
    List<DailySignature> all = signatures.all();
    if (all.isEmpty()) {
      boolean overdue =
          history.after(anchor.position(), 1).stream()
              .anyMatch(first -> day(first).isBefore(today.minusDays(1)));
      return overdue
          ? Optional.of(new ChainBreak(anchor.position() + 1, "no day has a signature"))
          : Optional.empty();
    }
    LocalDate expected = all.getFirst().date();
    for (DailySignature signature : all) {
      if (!signature.date().equals(expected)) {
        return Optional.of(new ChainBreak(signature.position(), "a day has no signature"));
      }
      expected = expected.plusDays(1);
    }
    return expected.isBefore(today)
        ? Optional.of(new ChainBreak(all.getLast().position(), "the last days have no signature"))
        : Optional.empty();
  }

  private static LocalDate day(ChainedEntry entry) {
    return LocalDate.ofInstant(entry.recordedAt(), ZoneOffset.UTC);
  }
}
