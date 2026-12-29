package com.kbi.document.application.service;

import com.kbi.document.application.port.in.ReplayDeadLettersUseCase;
import com.kbi.document.application.port.out.AuditTrail;
import com.kbi.document.application.port.out.ReplaySwitch;
import com.kbi.document.application.port.out.UnitOfWork;
import com.kbi.document.domain.AuditFact;
import java.util.List;

/** Starts a replay and records who asked for it. */
public class ReplayService implements ReplayDeadLettersUseCase {
  private final ReplaySwitch replaySwitch;
  private final UnitOfWork unitOfWork;
  private final AuditTrail audit;

  /** Creates the replay service from its collaborators. */
  public ReplayService(ReplaySwitch replaySwitch, UnitOfWork unitOfWork, AuditTrail audit) {
    this.replaySwitch = replaySwitch;
    this.unitOfWork = unitOfWork;
    this.audit = audit;
  }

  @Override
  public void replay(String operator) {
    unitOfWork.execute(() -> {
      audit.write(
          new AuditFact(operator, "dead-letters-replayed", "STARTED", List.of(), null), null);
      return operator;
    });
    replaySwitch.start();
  }
}
