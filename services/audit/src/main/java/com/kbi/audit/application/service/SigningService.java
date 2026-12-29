package com.kbi.audit.application.service;

import com.kbi.audit.application.port.in.SignChainUseCase;
import com.kbi.audit.application.port.out.LedgerRepository;
import com.kbi.audit.application.port.out.SignatureStore;
import com.kbi.audit.application.port.out.SigningKey;
import com.kbi.audit.domain.ChainHead;
import com.kbi.audit.domain.DailySignature;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;

/** Writes one signature for each day (FR-018). */
public class SigningService implements SignChainUseCase {
  private final LedgerRepository ledger;
  private final SignatureStore signatures;
  private final SigningKey key;
  private final Clock clock;

  /** Creates the signing service from its collaborators. */
  public SigningService(
      LedgerRepository ledger, SignatureStore signatures, SigningKey key, Clock clock) {
    this.ledger = ledger;
    this.signatures = signatures;
    this.key = key;
    this.clock = clock;
  }

  @Override
  public void signToday() {
    LocalDate today = LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC);
    if (signatures.exists(today)) {
      return;
    }
    ChainHead head = ledger.head();
    String text = DailySignature.signedText(today, head.position(), head.hash());
    signatures.create(new DailySignature(today, head.position(), head.hash(), key.sign(text)));
  }
}
