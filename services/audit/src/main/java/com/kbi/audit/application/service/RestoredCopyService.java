package com.kbi.audit.application.service;

import com.kbi.audit.application.model.VerificationResult;
import com.kbi.audit.application.port.in.CheckRestoredCopyUseCase;
import com.kbi.audit.application.port.out.LedgerHistory;
import com.kbi.audit.application.port.out.LedgerRepository;
import com.kbi.audit.application.port.out.SignatureStore;
import com.kbi.audit.application.port.out.SigningKey;
import com.kbi.audit.domain.ChainBreak;
import com.kbi.audit.domain.ChainHead;
import com.kbi.audit.domain.DailySignature;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;

/**
 * Checks the chain of a restored backup (AC-017). A copy ends where its backup was taken, so later
 * signatures point past its end and later days need none; nothing is written to the copy.
 */
public class RestoredCopyService implements CheckRestoredCopyUseCase {
  private final LedgerRepository ledger;
  private final LedgerHistory history;
  private final SignatureStore signatures;
  private final ChainWalk walk;

  /** Creates the check of a restored copy from its collaborators. */
  public RestoredCopyService(
      LedgerRepository ledger, LedgerHistory history, SignatureStore signatures, SigningKey key) {
    this.ledger = ledger;
    this.history = history;
    this.signatures = signatures;
    this.walk = new ChainWalk(history, key);
  }

  @Override
  public VerificationResult check(Instant takenAt) {
    ChainHead anchor = history.anchor();
    ChainHead head = ledger.head();
    LocalDate takenOn = LocalDate.ofInstant(takenAt, ZoneOffset.UTC);
    Optional<ChainBreak> difference =
        walk.chain(anchor, head).or(() -> signed(anchor, head, takenOn));
    return new VerificationResult(head.position(), difference.orElse(null));
  }

  private Optional<ChainBreak> signed(ChainHead anchor, ChainHead head, LocalDate takenOn) {
    for (DailySignature signature : signatures.all()) {
      Optional<ChainBreak> difference = walk.unverified(signature);
      if (difference.isEmpty()) {
        if (signature.position() <= head.position()) {
          difference = walk.changed(anchor, signature);
        } else if (signature.date().isBefore(takenOn)) {
          // A day signed before the backup was taken must be inside it.
          difference =
              Optional.of(new ChainBreak(signature.position(), "signed entries are missing"));
        }
      }
      if (difference.isPresent()) {
        return difference;
      }
    }
    return Optional.empty();
  }
}
