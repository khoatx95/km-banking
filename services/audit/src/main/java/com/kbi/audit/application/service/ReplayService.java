package com.kbi.audit.application.service;

import com.kbi.audit.application.port.in.ReplayDeadLettersUseCase;
import com.kbi.audit.application.port.out.ReplaySwitch;
import com.kbi.audit.application.port.out.UnitOfWork;
import com.kbi.audit.domain.AuditFact;
import java.util.List;

/** Starts a replay and records who asked for it (FR-009). */
public class ReplayService implements ReplayDeadLettersUseCase {
  private final ReplaySwitch replaySwitch;
  private final UnitOfWork unitOfWork;
  private final Journal journal;

  /** Creates the replay service from its collaborators. */
  public ReplayService(ReplaySwitch replaySwitch, UnitOfWork unitOfWork, Journal journal) {
    this.replaySwitch = replaySwitch;
    this.unitOfWork = unitOfWork;
    this.journal = journal;
  }

  @Override
  public void replay(String operator) {
    unitOfWork.execute(() -> {
      journal.write(
          new AuditFact(operator, "dead-letters-replayed", "STARTED", List.of(), null, null), null);
      return operator;
    });
    replaySwitch.start();
  }
}
