package com.kbi.audit.application.service;

import com.kbi.audit.application.port.out.LedgerHistory;
import com.kbi.audit.application.port.out.SigningKey;
import com.kbi.audit.domain.Chain;
import com.kbi.audit.domain.ChainBreak;
import com.kbi.audit.domain.ChainHead;
import com.kbi.audit.domain.ChainedEntry;
import com.kbi.audit.domain.DailySignature;
import java.util.List;
import java.util.Optional;

/** The comparisons that the daily verification and the check of a restored copy share. */
final class ChainWalk {
  private static final int BATCH = 1000;

  private final LedgerHistory history;
  private final SigningKey key;

  ChainWalk(LedgerHistory history, SigningKey key) {
    this.history = history;
    this.key = key;
  }

  /** The first difference between the anchor and the head. */
  Optional<ChainBreak> chain(ChainHead anchor, ChainHead head) {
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

  /** A break when the signature was not made by the key over this text. */
  Optional<ChainBreak> unverified(DailySignature signature) {
    return key.verify(signature.signedText(), signature.signature())
        ? Optional.empty()
        : Optional.of(new ChainBreak(signature.position(), "a signature does not verify"));
  }

  /** A break when the stored entry is no longer the one that was signed. */
  Optional<ChainBreak> changed(ChainHead anchor, DailySignature signature) {
    long position = signature.position();
    return hashAt(anchor, position)
        .filter(stored -> !stored.equals(signature.hash()))
        .map(stored -> new ChainBreak(position, "the entry differs from its signed hash"));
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
}
